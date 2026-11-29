package net.talaatharb.openehr;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.nedap.archie.adlparser.ADLParser;
import com.nedap.archie.aom.OperationalTemplate;
import com.nedap.archie.creation.ExampleJsonInstanceGenerator;
import com.nedap.archie.flattener.Flattener;
import com.nedap.archie.flattener.InMemoryFullArchetypeRepository;
import com.nedap.archie.json.JacksonUtil;
import net.talaatharb.openehr.PatientVisitScenarioTest.Metric;
import net.talaatharb.openehr.PatientVisitScenarioTest.Scenario;
import net.talaatharb.openehr.PatientVisitScenarioTest.Visit;
import net.talaatharb.openehr.entity.ArchetypeEntity;
import net.talaatharb.openehr.entity.CompositionEntity;
import net.talaatharb.openehr.entity.ContributionEntity;
import net.talaatharb.openehr.entity.EhrEntity;
import net.talaatharb.openehr.entity.EhrStatusEntity;
import net.talaatharb.openehr.entity.LocatableEntity;
import net.talaatharb.openehr.entity.TemplateEntity;
import net.talaatharb.openehr.entity.VersionEntity;
import net.talaatharb.openehr.entity.VersionedObjectEntity;
import net.talaatharb.openehr.repository.ArchetypeRepository;
import net.talaatharb.openehr.repository.CompositionRepository;
import net.talaatharb.openehr.repository.ContributionRepository;
import net.talaatharb.openehr.repository.DataValueRepository;
import net.talaatharb.openehr.repository.EhrRepository;
import net.talaatharb.openehr.repository.EhrStatusRepository;
import net.talaatharb.openehr.repository.LocatableRepository;
import net.talaatharb.openehr.repository.TemplateRepository;
import net.talaatharb.openehr.repository.VersionRepository;
import net.talaatharb.openehr.repository.VersionedObjectRepository;
import net.talaatharb.openehr.service.StaleVersionException;
import net.talaatharb.openehr.service.TemplateValidationService;
import net.talaatharb.openehr.service.VisitCommand;
import net.talaatharb.openehr.service.VisitCommand.Measurement;
import net.talaatharb.openehr.service.VisitCommand.TemplatePayload;
import net.talaatharb.openehr.service.VisitHistoryService;
import net.talaatharb.openehr.service.VisitHistoryService.ChartQuery;
import net.talaatharb.openehr.service.VisitService;
import net.talaatharb.openehr.service.VisitValidationException;
import net.talaatharb.openehr.service.VisitVersion;
import org.h2.api.Trigger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.openehr.referencemodels.BuiltinReferenceModels;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DataAccessException;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import static net.talaatharb.openehr.PatientVisitScenarioTest.CHRONIC;
import static net.talaatharb.openehr.PatientVisitScenarioTest.CLINICIAN;
import static net.talaatharb.openehr.PatientVisitScenarioTest.COMPOSITION_ARCHETYPE;
import static net.talaatharb.openehr.PatientVisitScenarioTest.DIAGNOSIS_ARCHETYPE;
import static net.talaatharb.openehr.PatientVisitScenarioTest.SCENARIOS;
import static net.talaatharb.openehr.PatientVisitScenarioTest.SUBJECT;
import static net.talaatharb.openehr.PatientVisitScenarioTest.TERMINOLOGY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisitServiceScenarioTest {

    private static final Logger LOG = LoggerFactory.getLogger(VisitServiceScenarioTest.class);
    private static final Instant SINCE = Instant.parse("2000-01-01T00:00:00Z");
    private static final ChartQuery SYSTOLIC = new ChartQuery(Metric.SYSTOLIC.archetype(), "at0001",
            DIAGNOSIS_ARCHETYPE, TERMINOLOGY, "at0002", "at0003");

    @TempDir
    Path directory;
    private ConfigurableApplicationContext application;
    private VisitService visits;
    private VisitHistoryService charts;
    private TransactionTemplate transaction;
    private final Map<String, String> patientIds = new HashMap<>();

    @BeforeEach
    void startAndSeedServices() {
        startApplication();
        transaction.executeWithoutResult(status -> {
            registerArchetype(COMPOSITION_ARCHETYPE, "COMPOSITION", "Synthetic workflow");
            registerArchetype(DIAGNOSIS_ARCHETYPE, "EVALUATION", "Synthetic workflow");
            for (Metric metric : Metric.values()) {
                registerArchetype(metric.archetype(), "OBSERVATION", "Synthetic workflow");
            }
            var template = new TemplateEntity();
            template.setTemplateKey("visit-template");
            template.setTemplateId("service-visit");
            template.setTemplateVersion("1");
            template.setRootArchetypeId(COMPOSITION_ARCHETYPE);
            template.setFormat("TEST_FIXTURE");
            template.setDefinition("Storage/workflow fixture, not an operational template");
            repository(TemplateRepository.class).saveAndFlush(template);
            for (Scenario scenario : SCENARIOS) {
                var ehr = new EhrEntity();
                ehr.setEhrId(id());
                ehr.setUidValue(scenario.ehrUid());
                ehr.setSystemId("service-tests");
                ehr.setTimeCreated(scenario.history().getFirst().time().toString());
                repository(EhrRepository.class).saveAndFlush(ehr);
                patientIds.put(scenario.ehrUid(), ehr.getEhrId());
                var node = new LocatableEntity();
                node.setId(id());
                node.setEhrId(ehr.getEhrId());
                node.setRmType("EHR_STATUS");
                node.setArchetypeNodeId("at0000");
                node.setNameValue("EHR status");
                repository(LocatableRepository.class).saveAndFlush(node);
                var ehrStatus = new EhrStatusEntity();
                ehrStatus.setId(node.getId());
                ehrStatus.setEhrId(ehr.getEhrId());
                ehrStatus.setSubject(SUBJECT);
                ehrStatus.setIsModifiable(true);
                ehrStatus.setIsQueryable(true);
                repository(EhrStatusRepository.class).saveAndFlush(ehrStatus);
            }
        });
        LOG.info("[Service setup] Seed all three patient histories through transactional visit services");
        for (Scenario scenario : SCENARIOS) {
            VisitCommand first = command(scenario, scenario.history().getFirst());
            var readings = new ArrayList<>(first.measurements());
            Measurement reading = readings.getFirst();
            readings.set(0, new Measurement(reading.archetypeId(), reading.nodeId(), reading.label(),
                    reading.magnitude().add(BigDecimal.ONE), reading.units(), reading.time(), null));
            VisitVersion original = visits.create(withMeasurements(first, readings));
            visits.correct(original.versionedObjectId(), original.versionUid(), first);
            visits.create(command(scenario, scenario.history().get(1)));
        }
    }

    private void startApplication() {
        application = SpringApplication.run(MigrationApplication.class,
                "--spring.datasource.url=jdbc:h2:file:" + directory.resolve("service-visits") + ";DB_CLOSE_ON_EXIT=FALSE",
                "--spring.datasource.username=sa", "--spring.datasource.password=",
                "--spring.datasource.hikari.maximum-pool-size=4", "--spring.datasource.hikari.connection-timeout=10000",
                "--spring.liquibase.enabled=true",
                "--spring.liquibase.change-log=classpath:db/changelog/db.changelog-master.xml",
                "--spring.jpa.hibernate.ddl-auto=none",
                "--spring.jpa.properties.hibernate.jdbc.time_zone=Pacific/Honolulu",
                "--spring.main.web-application-type=none", "--logging.level.root=WARN",
                "--openehr.service.system-id=service-tests", "--logging.level." + getClass().getName() + "=INFO");
        visits = application.getBean(VisitService.class);
        charts = application.getBean(VisitHistoryService.class);
        transaction = new TransactionTemplate(application.getBean(PlatformTransactionManager.class));
    }

    @AfterEach
    void close() {
        if (application != null) {
            application.close();
        }
    }

    static List<Scenario> scenarios() {
        return SCENARIOS;
    }

    @ParameterizedTest(name = "Patient scenario {index}")
    @MethodSource("scenarios")
    void visitsReviewHistoryWriteClinicalFindingsAndPersistAfterRestart(Scenario scenario) {
        String ehr = patient(scenario);
        LOG.info("[Service {}] Step 1: Resolve patient by public EHR UID", scenario.name());
        assertEquals(ehr, repository(EhrRepository.class).findByUidValue(scenario.ehrUid()).orElseThrow().getEhrId());
        LOG.info("[Service {}] Step 2: Review only current historical visits", scenario.name());
        assertChart(scenario, scenario.history());
        LOG.info("[Service {}] Step 3: Commit observations and diagnosis with one service call", scenario.name());
        VisitVersion saved = visits.create(command(scenario, scenario.today()));
        assertEquals(1, saved.revision());
        assertTrue(saved.versionUid().contains("::service-tests::"));
        var expected = new ArrayList<>(scenario.history());
        expected.add(scenario.today());
        LOG.info("[Service {}] Step 4: Reopen the H2 file and read the complete persisted chart", scenario.name());
        application.close();
        startApplication();
        assertChart(scenario, expected);
        LOG.info("[Service {}] Step 5: Other patients retain their own unchanged charts", scenario.name());
        for (Scenario other : SCENARIOS) {
            if (!other.equals(scenario)) {
                assertChart(other, other.history());
            }
        }
    }

    @Test
    void correctionsAndTombstonesRequireTheExpectedPatientScopedHead() {
        VisitVersion original = visits.create(command(CHRONIC, CHRONIC.today()));
        VisitVersion corrected = visits.correct(original.versionedObjectId(), original.versionUid(), command(CHRONIC, CHRONIC.today()));
        assertEquals(2, corrected.revision());
        assertFalse(corrected.compositionId().equals(original.compositionId()));
        var before = counts();
        assertThrows(StaleVersionException.class, () -> visits.correct(original.versionedObjectId(),
                original.versionUid(), command(CHRONIC, CHRONIC.today())));
        assertThrows(VisitValidationException.class, () -> visits.correct(original.versionedObjectId(),
                corrected.versionUid(), command(SCENARIOS.get(1), SCENARIOS.get(1).today())));
        assertThrows(VisitValidationException.class, () -> visits.delete(patient(SCENARIOS.get(1)),
                original.versionedObjectId(), corrected.versionUid(), CLINICIAN));
        assertEquals(before, counts());
        VisitVersion deleted = visits.delete(patient(CHRONIC), corrected.versionedObjectId(), corrected.versionUid(), CLINICIAN);
        assertEquals(3, deleted.revision());
        assertNull(deleted.compositionId());
        assertChart(CHRONIC, CHRONIC.history());
        assertThrows(StaleVersionException.class, () -> visits.correct(deleted.versionedObjectId(),
                deleted.versionUid(), command(CHRONIC, CHRONIC.today())));
        assertThrows(StaleVersionException.class, () -> visits.delete(patient(CHRONIC),
                deleted.versionedObjectId(), corrected.versionUid(), CLINICIAN));
        assertTrue(repository(VersionRepository.class).findByDataId(original.compositionId()).isPresent());
    }

    @Test
    void revisionsPreserveLogicalObjectUidsThatDifferFromStorageKeys() throws Exception {
        String logicalUid = id();
        String objectId = id();
        String originalUid = logicalUid + "::external-system::1";
        String owner = JacksonUtil.getObjectMapper().writeValueAsString(Map.of("namespace", "local", "type", "EHR",
                "id", Map.of("value", CHRONIC.ehrUid())));
        transaction.executeWithoutResult(status -> {
            var object = new VersionedObjectEntity();
            object.setId(objectId);
            object.setUidValue(logicalUid);
            object.setEhrId(patient(CHRONIC));
            object.setObjectType("COMPOSITION");
            object.setOwnerRef(owner);
            object.setTimeCreated(CHRONIC.today().time().toString());
            repository(VersionedObjectRepository.class).saveAndFlush(object);
            var node = new LocatableEntity();
            node.setId(id());
            node.setEhrId(patient(CHRONIC));
            node.setRmType("COMPOSITION");
            node.setArchetypeNodeId(COMPOSITION_ARCHETYPE);
            node.setNameValue("External snapshot");
            node.setUidValue(originalUid);
            repository(LocatableRepository.class).saveAndFlush(node);
            var composition = new CompositionEntity();
            composition.setId(node.getId());
            composition.setEhrId(patient(CHRONIC));
            composition.setLanguage("en");
            composition.setTerritory("GB");
            composition.setCategoryCode("433");
            composition.setCategoryValue("event");
            composition.setComposer(CLINICIAN);
            repository(CompositionRepository.class).saveAndFlush(composition);
            var contribution = new ContributionEntity();
            contribution.setId(id());
            contribution.setUidValue(contribution.getId());
            contribution.setEhrId(patient(CHRONIC));
            contribution.setAudit("{}");
            repository(ContributionRepository.class).saveAndFlush(contribution);
            var version = new VersionEntity();
            version.setId(id());
            version.setVersionedObjectId(objectId);
            version.setVersionUid(originalUid);
            version.setVersionType("ORIGINAL_VERSION");
            version.setContributionId(contribution.getId());
            version.setDataId(node.getId());
            version.setLifecycleStateCode("532");
            version.setCommitAudit("{}");
            version.setCanonicalPayload("{}");
            repository(VersionRepository.class).saveAndFlush(version);
        });
        VisitVersion corrected = visits.correct(objectId, originalUid, command(CHRONIC, CHRONIC.today()));
        assertEquals(logicalUid + "::service-tests::2", corrected.versionUid());
        assertEquals(objectId, corrected.versionedObjectId());
        VisitVersion deleted = visits.delete(patient(CHRONIC), objectId, corrected.versionUid(), CLINICIAN);
        assertEquals(logicalUid + "::service-tests::3", deleted.versionUid());
        assertChart(CHRONIC, CHRONIC.history());
    }

    @Test
    void aLateDatabaseFailureRollsBackEveryDraftRowAndContribution() {
        LOG.info("[Service rollback] Reject VERSION after graph insertion and assert every table is unchanged");
        var before = counts();
        var jdbc = application.getBean(JdbcTemplate.class);
        jdbc.execute("CREATE TRIGGER service_failure BEFORE INSERT ON oe_version FOR EACH ROW CALL \""
                + RejectVersionInsert.class.getName() + "\"");
        try {
            assertThrows(DataAccessException.class, () -> visits.create(command(CHRONIC, CHRONIC.today())));
        } finally {
            jdbc.execute("DROP TRIGGER service_failure");
        }
        assertEquals(before, counts());
        assertChart(CHRONIC, CHRONIC.history());
        assertNotNull(visits.create(command(CHRONIC, CHRONIC.today())));
    }

    @Test
    void servicesJoinTheCallersTransactionAndRollBackAnOtherwiseSealedVisit() {
        var before = counts();
        var reader = new TransactionTemplate(application.getBean(PlatformTransactionManager.class));
        reader.setReadOnly(true);
        reader.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        assertThrows(IllegalStateException.class, () -> transaction.executeWithoutResult(status -> {
            visits.create(command(CHRONIC, CHRONIC.today()));
            assertEquals(3, charts.history(patient(CHRONIC), SINCE, CHRONIC.today().time(), 0, 10).getNumberOfElements());
            reader.executeWithoutResult(ignored -> assertChart(CHRONIC, CHRONIC.history()));
            throw new IllegalStateException("Abort the enclosing clinical workflow");
        }));
        assertEquals(before, counts());
        assertChart(CHRONIC, CHRONIC.history());
    }

    @Test
    void competingCorrectionsProduceOneSuccessAndOneClearStaleEditError() throws Exception {
        VisitVersion original = visits.create(command(CHRONIC, CHRONIC.today()));
        long versionsBefore = repository(VersionRepository.class).count();
        long compositionsBefore = repository(CompositionRepository.class).count();
        long valuesBefore = repository(DataValueRepository.class).count();
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        LOG.info("[Service concurrency] Two independent callers correct the same expected head");
        try (var executor = Executors.newFixedThreadPool(2)) {
            var futures = new ArrayList<java.util.concurrent.Future<VisitVersion>>();
            for (int i = 0; i < 2; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for concurrent start");
                    }
                    return visits.correct(original.versionedObjectId(), original.versionUid(), command(CHRONIC, CHRONIC.today()));
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            int successes = 0;
            int stale = 0;
            for (var future : futures) {
                try {
                    assertEquals(2, future.get(30, TimeUnit.SECONDS).revision());
                    successes++;
                } catch (ExecutionException exception) {
                    assertInstanceOf(StaleVersionException.class, exception.getCause());
                    stale++;
                }
            }
            assertEquals(1, successes);
            assertEquals(1, stale);
        }
        assertEquals(versionsBefore + 1, repository(VersionRepository.class).count());
        assertEquals(compositionsBefore + 1, repository(CompositionRepository.class).count());
        assertEquals(valuesBefore + CHRONIC.today().readings().size() + 2, repository(DataValueRepository.class).count());
    }

    @Test
    void boundedHistoryHasInclusiveDatesStablePagesAndNoPatientLeakage() {
        VisitVersion first = visits.create(command(CHRONIC, CHRONIC.today()));
        VisitVersion second = visits.create(command(CHRONIC, CHRONIC.today()));
        var ids = new ArrayList<String>();
        for (int page = 0; page < 2; page++) {
            var slice = charts.history(patient(CHRONIC), CHRONIC.today().time(), CHRONIC.today().time(), page, 1);
            assertEquals(1, slice.getNumberOfElements());
            assertEquals(page == 0, slice.hasNext());
            ids.add(slice.getContent().getFirst().compositionId());
        }
        assertEquals(List.of(first.compositionId(), second.compositionId()).stream().sorted().toList(), ids);
        assertTrue(charts.history(patient(CHRONIC), CHRONIC.today().time(), CHRONIC.today().time(), 2, 1).isEmpty());
        var firstPage = charts.chart(patient(CHRONIC), SINCE, CHRONIC.today().time(), 0, 1, SYSTOLIC);
        assertEquals(1, firstPage.visits().getNumberOfElements());
        assertEquals(1, firstPage.measurements().size());
        assertEquals(1, firstPage.assessments().size());
        assertEquals(CHRONIC.history().getFirst().readings().getFirst().magnitude().stripTrailingZeros(),
                firstPage.measurements().getFirst().magnitude().stripTrailingZeros());
        assertThrows(VisitValidationException.class, () -> charts.history(patient(CHRONIC), SINCE, CHRONIC.today().time(), 0, 101));
        assertThrows(VisitValidationException.class, () -> charts.history(patient(CHRONIC), CHRONIC.today().time(), SINCE, 0, 10));
        assertThrows(VisitValidationException.class, () -> charts.history(patient(CHRONIC), SINCE, CHRONIC.today().time(), -1, 10));
        assertChart(SCENARIOS.get(1), SCENARIOS.get(1).history());
        var empty = charts.chart(patient(CHRONIC), SINCE, CHRONIC.history().getFirst().time().minusSeconds(1), 0, 10, SYSTOLIC);
        assertTrue(empty.visits().isEmpty());
        assertTrue(empty.measurements().isEmpty());
        assertTrue(empty.assessments().isEmpty());
        var command = command(CHRONIC, CHRONIC.today());
        var reading = command.measurements().getFirst();
        visits.create(withMeasurements(command, List.of(new Measurement(reading.archetypeId(), reading.nodeId(),
                reading.label(), reading.magnitude(), reading.units(), reading.time().plusSeconds(1), null))));
        assertEquals(2, charts.chart(patient(CHRONIC), command.time(), command.time(), 0, 10, SYSTOLIC).measurements().size());
        assertEquals(3, charts.chart(patient(CHRONIC), command.time(), command.time().plusSeconds(1), 0, 10, SYSTOLIC).measurements().size());
    }

    @Test
    void invalidInputAndEhrFlagsAreRejectedWithoutPartialWrites() {
        var before = counts();
        var command = command(CHRONIC, CHRONIC.today());
        Measurement reading = command.measurements().getFirst();
        assertThrows(VisitValidationException.class, () -> visits.create(withMeasurements(command, List.of(
                new Measurement(reading.archetypeId(), reading.nodeId(), reading.label(),
                        new BigDecimal("0.0000000000001"), reading.units(), reading.time(), null)))));
        assertThrows(VisitValidationException.class, () -> visits.create(withMeasurements(command, List.of(
                new Measurement(reading.archetypeId(), reading.nodeId(), reading.label(),
                        new BigDecimal("1e26"), reading.units(), reading.time(), null)))));
        assertThrows(VisitValidationException.class, () -> visits.create(withMeasurements(command, List.of(
                new Measurement(DIAGNOSIS_ARCHETYPE, reading.nodeId(), reading.label(),
                        reading.magnitude(), reading.units(), reading.time(), null)))));
        assertThrows(VisitValidationException.class, () -> visits.create(withMeasurements(command, List.of(
                new Measurement(reading.archetypeId(), reading.nodeId(), reading.label(),
                        reading.magnitude(), reading.units(), reading.time().plusNanos(1), null)))));
        assertThrows(VisitValidationException.class, () -> visits.create(new VisitCommand(command.ehrId(), command.templateKey(),
                command.time(), command.language(), command.territory(), "{} {}", command.location(), command.measurements(), command.assessment())));
        assertEquals(before, counts());
        transaction.executeWithoutResult(status -> {
            var ehrStatus = repository(EhrStatusRepository.class).findByEhrId(patient(CHRONIC)).orElseThrow();
            ehrStatus.setIsModifiable(false);
            ehrStatus.setIsQueryable(false);
            repository(EhrStatusRepository.class).saveAndFlush(ehrStatus);
        });
        assertThrows(VisitValidationException.class, () -> visits.create(command));
        assertThrows(VisitValidationException.class, () -> charts.history(patient(CHRONIC), SINCE, command.time(), 0, 10));
    }

    @ParameterizedTest
    @ValueSource(strings = {"OBSERVATION.fixture_numeric_result", "EVALUATION.fixture_assessment"})
    void registeredOpt2TemplatesAreARealProductionValidationBoundary(String name) throws Exception {
        var fixture = registerFixture(name);
        var json = JacksonUtil.getObjectMapper();
        var validator = application.getBean(TemplateValidationService.class);
        String canonical = json.writeValueAsString(fixture.instance());
        validator.validate(fixture.templateKey(), canonical);
        ObjectNode invalid = fixture.instance().deepCopy();
        if (name.startsWith("OBSERVATION")) {
            assertInstanceOf(ObjectNode.class, invalid.findParent("magnitude")).put("magnitude", 101);
        } else {
            assertInstanceOf(ObjectNode.class, invalid.at("/data/items/0/value")).put("value", "unexpected");
        }
        String invalidJson = json.writeValueAsString(invalid);
        assertThrows(VisitValidationException.class, () -> validator.validate(fixture.templateKey(), invalidJson));
        assertThrows(VisitValidationException.class, () -> validator.validate(fixture.templateKey(), canonical + "{}"));
        assertThrows(VisitValidationException.class, () -> validator.validate("visit-template", canonical));
        assertThrows(VisitValidationException.class, () -> validator.validate(fixture.templateKey(), "{\"_type\":\"COMPOSITION\"}"));
        var broken = repository(TemplateRepository.class).findById(fixture.templateKey()).orElseThrow();
        broken.setDefinition("null");
        repository(TemplateRepository.class).saveAndFlush(broken);
        assertThrows(VisitValidationException.class, () -> validator.validate(fixture.templateKey(), canonical));
    }

    @Test
    void validatedObservationPayloadsMustAgreeWithProjectedValuesAndRetainSafeJson() throws Exception {
        var fixture = registerFixture("OBSERVATION.fixture_numeric_result");
        var json = JacksonUtil.getObjectMapper();
        var value = assertInstanceOf(ObjectNode.class, fixture.instance().findParent("magnitude"));
        value.put("magnitude", 42);
        VisitCommand regular = command(CHRONIC, CHRONIC.today());
        var diagnosis = regular.assessment();
        String note = "Quoted \"assessment\"\nfollow-up";
        VisitCommand base = new VisitCommand(regular.ehrId(), regular.templateKey(), regular.time(),
                regular.language(), regular.territory(), regular.composer(), regular.location(), regular.measurements(),
                new VisitCommand.Assessment(diagnosis.archetypeId(), diagnosis.diagnosisNodeId(), diagnosis.noteNodeId(),
                        diagnosis.terminologyId(), diagnosis.code(), diagnosis.label(), note, null));
        fixture.instance().set("subject", json.readTree(SUBJECT));
        fixture.instance().remove("provider");
        assertInstanceOf(ObjectNode.class, fixture.instance().at("/data/origin")).put("value", base.time().toString());
        assertInstanceOf(ObjectNode.class, fixture.instance().at("/data/events/0/time")).put("value", base.time().toString());
        String canonical = json.writeValueAsString(fixture.instance());
        var payload = new TemplatePayload(fixture.templateKey(), canonical);
        var reading = new Measurement(fixture.archetypeId(), "id5", "Quoted \"score\"\nlabel",
                new BigDecimal("42"), "1", base.time(), payload);
        var before = counts();
        var mismatch = new Measurement(reading.archetypeId(), reading.nodeId(), reading.label(),
                new BigDecimal("43"), "1", base.time(), payload);
        assertThrows(VisitValidationException.class, () -> visits.create(withMeasurements(base, List.of(mismatch))));
        assertEquals(before, counts());
        VisitVersion saved = visits.create(withMeasurements(base, List.of(reading)));
        assertNotNull(saved);
        var query = new ChartQuery(fixture.archetypeId(), "id5", DIAGNOSIS_ARCHETYPE, TERMINOLOGY, "at0002", "at0003");
        var chart = charts.chart(base.ehrId(), base.time(), base.time(), 0, 10, query);
        assertEquals(0, new BigDecimal("42").compareTo(chart.measurements().getFirst().magnitude()));
        assertEquals("DV_QUANTITY", json.readTree(chart.measurements().getFirst().canonicalPayload()).path("_type").asText());
        assertEquals(note, chart.assessments().getFirst().note());
        var storedNote = repository(DataValueRepository.class).findAll().stream()
                .filter(row -> note.equals(row.getTextValue())).findFirst().orElseThrow();
        assertEquals(note, json.readTree(storedNote.getCanonicalPayload()).path("value").asText());
        var stored = repository(LocatableRepository.class).findAll().stream()
                .filter(node -> canonical.equals(node.getRmPayload())).toList();
        assertEquals(1, stored.size());
        assertEquals(fixture.templateKey(), stored.getFirst().getTemplateKey());
    }

    private void assertChart(Scenario scenario, List<Visit> expected) {
        for (Metric metric : Metric.values()) {
            var query = new ChartQuery(metric.archetype(), "at0001", DIAGNOSIS_ARCHETYPE, TERMINOLOGY, "at0002", "at0003");
            var chart = charts.chart(patient(scenario), SINCE, scenario.today().time(), 0, 100, query);
            assertEquals(expected.size(), chart.visits().getNumberOfElements());
            assertEquals(expected.stream().map(visit -> visit.diagnosis().code()).toList(),
                    chart.assessments().stream().map(row -> row.code()).toList());
            assertEquals(expected.stream().map(visit -> visit.diagnosis().note()).toList(),
                    chart.assessments().stream().map(row -> row.note()).toList());
            assertEquals(expected.stream().flatMap(visit -> visit.readings().stream())
                            .filter(reading -> reading.metric() == metric).map(reading -> reading.magnitude().stripTrailingZeros()).toList(),
                    chart.measurements().stream().map(row -> row.magnitude().stripTrailingZeros()).toList());
            for (var row : chart.measurements()) {
                assertEquals(metric.units, row.units());
            }
        }
    }

    private VisitCommand command(Scenario scenario, Visit visit) {
        return new VisitCommand(patient(scenario), "visit-template", visit.time(), "en", "GB", CLINICIAN, "Outpatient clinic",
                visit.readings().stream().map(reading -> new Measurement(reading.metric().archetype(), "at0001",
                        reading.metric().label, reading.magnitude(), reading.metric().units, visit.time(), null)).toList(),
                new VisitCommand.Assessment(DIAGNOSIS_ARCHETYPE, "at0002", "at0003", TERMINOLOGY,
                        visit.diagnosis().code(), visit.diagnosis().label(), visit.diagnosis().note(), null));
    }

    private static VisitCommand withMeasurements(VisitCommand base, List<Measurement> readings) {
        return new VisitCommand(base.ehrId(), base.templateKey(), base.time(), base.language(), base.territory(),
                base.composer(), base.location(), readings, base.assessment());
    }

    private Fixture registerFixture(String name) throws Exception {
        String archetypeId = "openEHR-EHR-" + name + ".v1.0.0";
        String adl;
        try (var stream = Objects.requireNonNull(getClass().getResourceAsStream("/archetypes/" + archetypeId + ".adls"))) {
            adl = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var archetype = new ADLParser().parse(adl);
        var repository = new InMemoryFullArchetypeRepository();
        repository.addArchetype(archetype);
        repository.compile(BuiltinReferenceModels.getMetaModelProvider());
        for (var result : repository.getAllValidationResults()) {
            assertTrue(result.passes(), () -> result.getErrors().toString());
        }
        var template = (OperationalTemplate) new Flattener(repository, BuiltinReferenceModels.getMetaModelProvider())
                .createOperationalTemplate(true).flatten(archetype);
        var json = JacksonUtil.getObjectMapper();
        ObjectNode instance = json.valueToTree(
                new ExampleJsonInstanceGenerator(BuiltinReferenceModels.getMetaModelProvider(), "en").generate(template));
        // The example generator emits the local root node ID, not its archetype ID.
        instance.put("archetype_node_id", archetypeId);
        registerArchetype(archetypeId, archetype.getDefinition().getRmTypeName(), adl);
        var stored = new TemplateEntity();
        stored.setTemplateKey(id());
        stored.setTemplateId(name);
        stored.setTemplateVersion("1");
        stored.setRootArchetypeId(archetypeId);
        stored.setFormat("OPT2_JSON");
        stored.setDefinition(json.writeValueAsString(template));
        repository(TemplateRepository.class).saveAndFlush(stored);
        return new Fixture(archetypeId, stored.getTemplateKey(), instance);
    }

    private void registerArchetype(String id, String type, String definition) {
        var archetype = new ArchetypeEntity();
        archetype.setArchetypeId(id);
        archetype.setRmType(type);
        archetype.setRmVersion("1.1.0");
        archetype.setAdlVersion("2.0.6");
        archetype.setOriginalLanguage("en");
        archetype.setConcept(type);
        archetype.setDefinition(definition);
        repository(ArchetypeRepository.class).saveAndFlush(archetype);
    }

    private Map<String, Long> counts() {
        var result = new HashMap<String, Long>();
        application.getBeansOfType(JpaRepository.class).forEach((name, repository) -> result.put(name, repository.count()));
        return result;
    }

    private String patient(Scenario scenario) {
        return patientIds.get(scenario.ehrUid());
    }

    private <R> R repository(Class<R> type) {
        return application.getBean(type);
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }

    private record Fixture(String archetypeId, String templateKey, ObjectNode instance) { }

    public static class RejectVersionInsert implements Trigger {
        @Override
        public void fire(Connection connection, Object[] oldRow, Object[] newRow) throws SQLException {
            throw new SQLException("Injected VERSION failure after graph insertion", "23513");
        }
    }
}
