package net.talaatharb.openehr;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.Objects;
import java.util.UUID;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.nedap.archie.adlparser.ADLParser;
import com.nedap.archie.aom.OperationalTemplate;
import com.nedap.archie.creation.ExampleJsonInstanceGenerator;
import com.nedap.archie.flattener.Flattener;
import com.nedap.archie.flattener.InMemoryFullArchetypeRepository;
import com.nedap.archie.json.JacksonUtil;
import com.nedap.archie.rm.RMObject;
import com.nedap.archie.rminfo.ArchieRMInfoLookup;
import com.nedap.archie.rmobjectvalidator.RMObjectValidator;
import com.nedap.archie.rmobjectvalidator.ValidationConfiguration;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openehr.referencemodels.BuiltinReferenceModels;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArchetypeFixtureTest {

    private static final Logger LOG = LoggerFactory.getLogger(ArchetypeFixtureTest.class);

    @TempDir
    Path directory;

    @ParameterizedTest
    @ValueSource(strings = {"OBSERVATION.fixture_numeric_result", "EVALUATION.fixture_assessment"})
    void validatesOriginalArchetypesAndRoundTripsTheirOperationalTemplatesAndInstances(String fixture) throws Exception {
        String id = "openEHR-EHR-" + fixture + ".v1.0.0";
        String adl;
        try (var stream = Objects.requireNonNull(getClass().getResourceAsStream("/archetypes/" + id + ".adls"))) {
            adl = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        LOG.info("[{}] Step 1: Parse and compile the original ADL 2 fixture", fixture);
        var archetype = new ADLParser().parse(adl);
        var repository = new InMemoryFullArchetypeRepository();
        repository.addArchetype(archetype);
        repository.compile(BuiltinReferenceModels.getMetaModelProvider());
        assertFalse(repository.getAllValidationResults().isEmpty());
        for (var result : repository.getAllValidationResults()) {
            assertTrue(result.passes(), () -> result.getErrors().toString());
        }
        var template = (OperationalTemplate) new Flattener(repository, BuiltinReferenceModels.getMetaModelProvider())
                .createOperationalTemplate(true).flatten(archetype);
        var mapper = JacksonUtil.getObjectMapper();
        ObjectNode instance = mapper.valueToTree(
                new ExampleJsonInstanceGenerator(BuiltinReferenceModels.getMetaModelProvider(), "en").generate(template));
        var validator = new RMObjectValidator(ArchieRMInfoLookup.getInstance(), repository,
                new ValidationConfiguration.Builder().build());
        String canonical = mapper.writeValueAsString(instance);
        LOG.info("[{}] Step 2: Validate the generated RM instance, including RM invariants", fixture);
        var messages = validator.validate(template, mapper.readValue(canonical, RMObject.class));
        assertTrue(messages.isEmpty(), messages::toString);
        ObjectNode invalid = instance.deepCopy();
        if (fixture.startsWith("OBSERVATION")) {
            assertInstanceOf(ObjectNode.class, invalid.findParent("magnitude")).put("magnitude", 101.0);
        } else {
            assertInstanceOf(ObjectNode.class, invalid.at("/data/items/0/value")).put("value", "unexpected");
        }
        LOG.info("[{}] Step 3: Reject an instance that violates the archetype's value constraint", fixture);
        assertFalse(validator.validate(template,
                mapper.readValue(mapper.writeValueAsString(invalid), RMObject.class)).isEmpty());

        String url = "jdbc:h2:file:" + directory.resolve("validated-fixtures") + ";DB_CLOSE_ON_EXIT=FALSE";
        try (var context = SpringApplication.run(MigrationApplication.class,
                "--spring.datasource.url=" + url, "--spring.datasource.username=sa", "--spring.datasource.password=",
                "--spring.liquibase.enabled=true",
                "--spring.liquibase.change-log=classpath:db/changelog/db.changelog-master.xml",
                "--spring.main.web-application-type=none", "--logging.level.root=WARN",
                "--logging.level." + getClass().getName() + "=INFO")) {
            assertTrue(context.isActive());
        }
        LOG.info("[{}] Step 4: Store the ADL, generated OPT2 JSON and validated root payload", fixture);
        String templateKey = UUID.randomUUID().toString();
        String rootId = UUID.randomUUID().toString();
        try (var connection = DriverManager.getConnection(url, "sa", "")) {
            connection.setAutoCommit(false);
            try (var statement = connection.prepareStatement("""
                    INSERT INTO oe_archetype (archetype_id,rm_type,rm_version,adl_version,original_language,concept,definition)
                    VALUES (?,?,'1.1.0','2.0.6','en',?,?)
                    """)) {
                statement.setString(1, id);
                statement.setString(2, archetype.getDefinition().getRmTypeName());
                statement.setString(3, fixture);
                statement.setString(4, adl);
                statement.executeUpdate();
            }
            try (var statement = connection.prepareStatement("""
                    INSERT INTO oe_template (template_key,template_id,template_version,root_archetype_id,format,definition)
                    VALUES (?,?,'1',?,'OPT2_JSON',?)
                    """)) {
                statement.setString(1, templateKey);
                statement.setString(2, fixture);
                statement.setString(3, id);
                statement.setString(4, mapper.writeValueAsString(template));
                statement.executeUpdate();
            }
            try (var statement = connection.prepareStatement("""
                    INSERT INTO oe_locatable (id,rm_type,archetype_node_id,name_value,archetype_id,template_key,rm_payload)
                    VALUES (?,?,?,?,?,?,?)
                    """)) {
                statement.setString(1, rootId);
                statement.setString(2, archetype.getDefinition().getRmTypeName());
                statement.setString(3, instance.path("archetype_node_id").asText());
                statement.setString(4, instance.path("name").path("value").asText());
                statement.setString(5, id);
                statement.setString(6, templateKey);
                statement.setString(7, canonical);
                statement.executeUpdate();
            }
            connection.commit();
        }
        LOG.info("[{}] Step 5: Reopen the H2 file and validate the stored template and payload again", fixture);
        try (var connection = DriverManager.getConnection(url, "sa", "");
             var statement = connection.prepareStatement("""
                     SELECT n.rm_payload,t.definition,a.definition FROM oe_locatable n
                     JOIN oe_template t ON t.template_key=n.template_key
                     JOIN oe_archetype a ON a.archetype_id=n.archetype_id WHERE n.id=?
                     """)) {
            statement.setString(1, rootId);
            try (var rows = statement.executeQuery()) {
                assertTrue(rows.next());
                assertEquals(canonical, rows.getString(1));
                assertEquals(adl, rows.getString(3));
                var storedTemplate = mapper.readValue(rows.getString(2), OperationalTemplate.class);
                var stored = mapper.readValue(rows.getString(1), RMObject.class);
                var storedMessages = validator.validate(storedTemplate, stored);
                assertTrue(storedMessages.isEmpty(), storedMessages::toString);
            }
        }
    }
}
