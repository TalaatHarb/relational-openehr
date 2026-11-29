package net.talaatharb.openehr;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.sql.DataSource;

import jakarta.persistence.Column;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Id;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Table;
import net.talaatharb.openehr.dto.ArchetypeDto;
import net.talaatharb.openehr.dto.CompositionDto;
import net.talaatharb.openehr.dto.DataValueDto;
import net.talaatharb.openehr.dto.EventContextDto;
import net.talaatharb.openehr.dto.FolderItemDto;
import net.talaatharb.openehr.dto.LocatableDto;
import net.talaatharb.openehr.dto.VersionDto;
import net.talaatharb.openehr.entity.ArchetypeEntity;
import net.talaatharb.openehr.entity.CompositionEntity;
import net.talaatharb.openehr.entity.ContributionEntity;
import net.talaatharb.openehr.entity.DataValueEntity;
import net.talaatharb.openehr.entity.EhrEntity;
import net.talaatharb.openehr.entity.ElementEntity;
import net.talaatharb.openehr.entity.EntryEntity;
import net.talaatharb.openehr.entity.EventContextEntity;
import net.talaatharb.openehr.entity.EventEntity;
import net.talaatharb.openehr.entity.FolderEntity;
import net.talaatharb.openehr.entity.FolderItemEntity;
import net.talaatharb.openehr.entity.FolderItemId;
import net.talaatharb.openehr.entity.HistoryEntity;
import net.talaatharb.openehr.entity.ItemStructureEntity;
import net.talaatharb.openehr.entity.LocatableEntity;
import net.talaatharb.openehr.entity.VersionEntity;
import net.talaatharb.openehr.entity.VersionedObjectEntity;
import net.talaatharb.openehr.mapper.ArchetypeMapper;
import net.talaatharb.openehr.mapper.CompositionMapper;
import net.talaatharb.openehr.mapper.DataValueMapper;
import net.talaatharb.openehr.mapper.EventContextMapper;
import net.talaatharb.openehr.mapper.FolderItemMapper;
import net.talaatharb.openehr.mapper.LocatableMapper;
import net.talaatharb.openehr.mapper.VersionMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.data.repository.support.Repositories;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JpaMappingTest {

    private static final Logger LOG = LoggerFactory.getLogger(JpaMappingTest.class);
    private static final String TIME = "2026-07-10T12:00:00+02:00";

    @TempDir
    Path directory;

    private ConfigurableApplicationContext application;
    private EntityManager entityManager;

    @BeforeEach
    void migrateAndStartJpa() {
        application = SpringApplication.run(MigrationApplication.class,
                "--spring.datasource.url=jdbc:h2:file:" + directory.resolve("jpa-mapping") + ";DB_CLOSE_ON_EXIT=FALSE",
                "--spring.datasource.username=sa", "--spring.datasource.password=",
                "--spring.liquibase.enabled=true",
                "--spring.liquibase.change-log=classpath:db/changelog/db.changelog-master.xml",
                "--spring.jpa.hibernate.ddl-auto=none", "--spring.main.web-application-type=none",
                "--spring.jpa.properties.hibernate.jdbc.time_zone=Pacific/Honolulu",
                "--logging.level.root=WARN", "--logging.level." + getClass().getName() + "=INFO");
        entityManager = application.getBean(EntityManagerFactory.class).createEntityManager();
    }

    @AfterEach
    void closeJpa() {
        if (entityManager != null) {
            if (entityManager.getTransaction().isActive()) {
                entityManager.getTransaction().rollback();
            }
            entityManager.close();
        }
        if (application != null) {
            application.close();
        }
    }

    @Test
    void everyMigratedTableAndColumnHasAQueryableJpaMappingAndRepository() throws SQLException {
        LOG.info("[JPA schema] Compare mapped columns and primary keys with the actual migrated database");
        var repositories = new Repositories(application);
        try (Connection connection = application.getBean(DataSource.class).getConnection()) {
            var actualTables = new HashSet<String>();
            try (var rows = connection.getMetaData().getTables(connection.getCatalog(), connection.getSchema(),
                    "%", new String[]{"BASE TABLE", "TABLE"})) {
                while (rows.next()) {
                    String table = rows.getString("TABLE_NAME").toLowerCase(Locale.ROOT);
                    if (table.startsWith("oe_")) {
                        actualTables.add(table);
                    }
                }
            }
            var mappedTables = new HashSet<String>();
            for (var entity : entityManager.getMetamodel().getEntities()) {
                Class<?> type = entity.getJavaType();
                assertTrue(repositories.hasRepositoryFor(type), "Missing repository for " + type.getSimpleName());
                String table = type.getAnnotation(Table.class).name();
                mappedTables.add(table);
                Set<String> columns = Arrays.stream(type.getDeclaredFields())
                        .filter(field -> field.isAnnotationPresent(Column.class))
                        .map(field -> field.getAnnotation(Column.class).name()).collect(Collectors.toSet());
                assertEquals(databaseColumns(connection, table, false), columns, table + " column coverage");
                Set<String> identifiers = Arrays.stream(type.getDeclaredFields())
                        .filter(field -> field.isAnnotationPresent(Id.class))
                        .map(field -> field.getAnnotation(Column.class).name()).collect(Collectors.toSet());
                assertEquals(databaseColumns(connection, table, true), identifiers, table + " primary key");
                assertNotNull(entityManager.createQuery("SELECT e FROM " + entity.getName() + " e").getResultList());
            }
            assertEquals(actualTables, mappedTables);
        }
    }

    @Test
    void mapsAndPersistsAClinicalGraphWithLargePayloadsGeneratedValuesAndSnapshotGuards() {
        LOG.info("[JPA visit] Step 1: Persist metadata and a patient's composition through DTO mappers");
        var archetypeMapper = application.getBean(ArchetypeMapper.class);
        var compositionMapper = application.getBean(CompositionMapper.class);
        var contextMapper = application.getBean(EventContextMapper.class);
        var valueMapper = application.getBean(DataValueMapper.class);
        var versionMapper = application.getBean(VersionMapper.class);
        entityManager.getTransaction().begin();

        var archetype = new ArchetypeDto();
        archetype.setArchetypeId("openEHR-EHR-COMPOSITION.jpa_fixture.v1");
        archetype.setRmType("COMPOSITION");
        archetype.setRmVersion("1.1.0");
        archetype.setAdlVersion("2.0.6");
        archetype.setOriginalLanguage("en");
        archetype.setConcept("JPA storage sample");
        archetype.setDefinition("Original synthetic metadata fixture\n" + "definition ".repeat(7_000));
        persist(archetypeMapper.toEntity(archetype));

        var ehr = new EhrEntity();
        ehr.setEhrId(id());
        ehr.setUidValue(id());
        ehr.setSystemId("jpa-tests");
        ehr.setTimeCreated(TIME);
        persist(ehr);
        LocatableEntity root = locatable(ehr.getEhrId(), null, "COMPOSITION", null);
        root.setArchetypeId(archetype.getArchetypeId());
        entityManager.flush();
        assertEquals(root.getId(), root.getRootId());

        var composition = new CompositionDto();
        composition.setId(root.getId());
        composition.setEhrId(ehr.getEhrId());
        composition.setLanguage("en");
        composition.setTerritory("GB");
        composition.setCategoryCode("433");
        composition.setCategoryValue("event");
        composition.setComposer("{\"_type\":\"PARTY_IDENTIFIED\",\"name\":\"Fixture clinician\"}");
        CompositionEntity storedComposition = persist(compositionMapper.toEntity(composition));
        assertEquals("COMPOSITION", storedComposition.getRmType());

        var context = new EventContextDto();
        context.setId(id());
        context.setCompositionId(root.getId());
        context.setStartTime(TIME);
        context.setSettingCode("238");
        context.setSettingValue("other care");
        EventContextEntity eventContext = persist(contextMapper.toEntity(context));
        assertEquals(LocalDateTime.parse("2026-07-10T10:00:00"), eventContext.getStartTimeUtc());
        assertEquals("EXACT", eventContext.getStartTimeStatus());
        assertEquals("ABSENT", eventContext.getEndTimeStatus());
        eventContext.setStartTime("2026-07-10T12:15:00+02:00");
        entityManager.flush();
        assertEquals(LocalDateTime.parse("2026-07-10T10:15:00"), eventContext.getStartTimeUtc());

        LOG.info("[JPA visit] Step 2: Persist an observation, event and precise quantity with a large canonical payload");
        LocatableEntity observation = locatable(ehr.getEhrId(), root.getId(), "OBSERVATION", "content");
        var entry = new EntryEntity();
        entry.setId(observation.getId());
        entry.setCompositionId(root.getId());
        entry.setEntryType("OBSERVATION");
        entry.setLanguage("en");
        entry.setEncoding("UTF-8");
        entry.setSubject("{\"_type\":\"PARTY_SELF\"}");
        persist(entry);
        LocatableEntity historyNode = locatable(ehr.getEhrId(), observation.getId(), "HISTORY", "data");
        var history = new HistoryEntity();
        history.setId(historyNode.getId());
        history.setEntryId(observation.getId());
        history.setOrigin(TIME);
        persist(history);
        assertEquals("OBSERVATION", history.getOwnerEntryType());
        assertEquals(LocalDateTime.parse("2026-07-10T10:00:00"), history.getOriginUtc());
        LocatableEntity eventNode = locatable(ehr.getEhrId(), history.getId(), "POINT_EVENT", "events");
        var event = new EventEntity();
        event.setId(eventNode.getId());
        event.setHistoryId(history.getId());
        event.setEventType("POINT_EVENT");
        event.setTimeValue(TIME);
        persist(event);
        assertEquals(LocalDateTime.parse("2026-07-10T10:00:00"), event.getEventTimeUtc());
        LocatableEntity treeNode = locatable(ehr.getEhrId(), event.getId(), "ITEM_TREE", "data");
        var tree = new ItemStructureEntity();
        tree.setId(treeNode.getId());
        tree.setStructureType("ITEM_TREE");
        persist(tree);
        var quantity = new DataValueDto();
        quantity.setId(id());
        quantity.setRmType("DV_QUANTITY");
        quantity.setMagnitude(new BigDecimal("136.123456789012"));
        quantity.setUnits("mm[Hg]");
        quantity.setCanonicalPayload("{\"_type\":\"DV_QUANTITY\",\"magnitude\":136.123456789012,"
                + "\"units\":\"mm[Hg]\",\"fixture_padding\":\"" + "x".repeat(75_000) + "\"}");
        DataValueEntity value = persist(valueMapper.toEntity(quantity));
        assertEquals("NOT_APPLICABLE", value.getTemporalTimeStatus());
        DataValueDto expectedValue = valueMapper.toDto(value);
        LocatableEntity elementNode = locatable(ehr.getEhrId(), tree.getId(), "ELEMENT", "items");
        var element = new ElementEntity();
        element.setId(elementNode.getId());
        element.setValueId(value.getId());
        persist(element);

        LOG.info("[JPA visit] Step 3: Insert the version last and read the trigger-generated revision");
        var object = new VersionedObjectEntity();
        object.setId(id());
        object.setUidValue(id());
        object.setEhrId(ehr.getEhrId());
        object.setObjectType("COMPOSITION");
        object.setOwnerRef("{}");
        object.setTimeCreated(TIME);
        persist(object);
        var contribution = new ContributionEntity();
        contribution.setId(id());
        contribution.setUidValue(id());
        contribution.setEhrId(ehr.getEhrId());
        contribution.setAudit("{}");
        persist(contribution);
        var version = new VersionDto();
        version.setId(id());
        version.setVersionedObjectId(object.getId());
        version.setVersionUid(object.getUidValue() + "::jpa-tests::1");
        version.setVersionType("ORIGINAL_VERSION");
        version.setContributionId(contribution.getId());
        version.setDataId(root.getId());
        version.setLifecycleStateCode("532");
        version.setCommitAudit("{}");
        version.setCanonicalPayload("{}");
        VersionEntity storedVersion = persist(versionMapper.toEntity(version));
        assertEquals(1, storedVersion.getRevision());
        VersionDto expectedVersion = versionMapper.toDto(storedVersion);
        EventContextDto expectedContext = contextMapper.toDto(eventContext);
        entityManager.getTransaction().commit();
        entityManager.clear();

        LOG.info("[JPA visit] Step 4: Reload through JPA and verify DTO payloads, nulls, numeric precision and generated columns");
        assertEquals(archetype, archetypeMapper.toDto(entityManager.find(ArchetypeEntity.class, archetype.getArchetypeId())));
        assertEquals(expectedValue, valueMapper.toDto(entityManager.find(DataValueEntity.class, quantity.getId())));
        assertEquals(expectedContext, contextMapper.toDto(entityManager.find(EventContextEntity.class, context.getId())));
        assertEquals(expectedVersion, versionMapper.toDto(entityManager.find(VersionEntity.class, version.getId())));
        assertEquals(root.getId(), entityManager.find(LocatableEntity.class, element.getId()).getRootId());

        LOG.info("[JPA visit] Step 5: An ORM update must not bypass the sealed-snapshot guard");
        entityManager.getTransaction().begin();
        entityManager.find(DataValueEntity.class, quantity.getId()).setMagnitude(BigDecimal.ZERO);
        assertThrows(PersistenceException.class, entityManager::flush);
        entityManager.getTransaction().rollback();
        entityManager.close();
        entityManager = application.getBean(EntityManagerFactory.class).createEntityManager();
        assertEquals(expectedValue, valueMapper.toDto(entityManager.find(DataValueEntity.class, quantity.getId())));
    }

    @Test
    void mapsFolderItemsWithTheirCompositePrimaryKeyAndLargeReferencePayload() {
        LOG.info("[JPA folder] Persist and reload two items with the same folder and distinct ordinal keys");
        var mapper = application.getBean(FolderItemMapper.class);
        entityManager.getTransaction().begin();
        LocatableEntity node = locatable(null, null, "FOLDER", null);
        var folder = new FolderEntity();
        folder.setId(node.getId());
        persist(folder);
        var first = new FolderItemDto();
        first.setFolderId(folder.getId());
        first.setOrdinal(0);
        first.setItemRef("{\"namespace\":\"fixture\",\"id\":{\"value\":\"" + "r".repeat(70_000) + "\"}}");
        var second = new FolderItemDto();
        second.setFolderId(folder.getId());
        second.setOrdinal(1);
        second.setItemRef("{\"namespace\":\"fixture\",\"id\":{\"value\":\"second-document\"}}");
        persist(mapper.toEntity(first));
        persist(mapper.toEntity(second));
        LocatableEntity nested = locatable(null, folder.getId(), "FOLDER", "folders");
        var nestedFolder = new FolderEntity();
        nestedFolder.setId(nested.getId());
        persist(nestedFolder);
        LocatableEntity other = locatable(null, null, "FOLDER", null);
        var otherFolder = new FolderEntity();
        otherFolder.setId(other.getId());
        persist(otherFolder);
        nested.setParentId(other.getId());
        entityManager.flush();
        assertEquals(other.getId(), nested.getRootId(), "Generated root must refresh after a draft reparent");
        entityManager.getTransaction().commit();
        entityManager.clear();
        assertEquals(first, mapper.toDto(entityManager.find(FolderItemEntity.class, new FolderItemId(folder.getId(), 0))));
        assertEquals(second, mapper.toDto(entityManager.find(FolderItemEntity.class, new FolderItemId(folder.getId(), 1))));
        assertEquals(other.getId(), entityManager.find(LocatableEntity.class, nested.getId()).getRootId());
    }

    private LocatableEntity locatable(String ehr, String parent, String type, String attribute) {
        var dto = new LocatableDto();
        dto.setId(id());
        dto.setEhrId(ehr);
        dto.setParentId(parent);
        dto.setRmType(type);
        dto.setArchetypeNodeId("at0000");
        dto.setNameValue(type);
        dto.setAttributeName(attribute);
        return persist(application.getBean(LocatableMapper.class).toEntity(dto));
    }

    private <E> E persist(E entity) {
        entityManager.persist(entity);
        entityManager.flush();
        return entity;
    }

    private Set<String> databaseColumns(Connection connection, String table, boolean identifiers) throws SQLException {
        var result = new HashSet<String>();
        try (var rows = identifiers
                ? connection.getMetaData().getPrimaryKeys(connection.getCatalog(), connection.getSchema(), table.toUpperCase(Locale.ROOT))
                : connection.getMetaData().getColumns(connection.getCatalog(), connection.getSchema(), table.toUpperCase(Locale.ROOT), null)) {
            while (rows.next()) {
                result.add(rows.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
            }
        }
        return result;
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }
}
