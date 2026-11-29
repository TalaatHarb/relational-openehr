package net.talaatharb.openehr;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchemaMigrationTest {

    private static final int MIGRATION_COUNT = 39;

    @TempDir
    Path directory;

    @Test
    void migratesPersistsReopensAndRollsBackOnConfiguredDatabase() throws Exception {
        String url = System.getenv().getOrDefault("TEST_DB_URL",
                "jdbc:h2:file:" + directory.resolve("openehr") + ";DB_CLOSE_ON_EXIT=FALSE");
        String username = System.getenv().getOrDefault("TEST_DB_USERNAME", "sa");
        String password = System.getenv().getOrDefault("TEST_DB_PASSWORD", "");

        migrate(url, username, password);
        String ehrId = UUID.randomUUID().toString();
        try (Connection connection = DriverManager.getConnection(url, username, password)) {
            assertEquals(MIGRATION_COUNT, count(connection, "DATABASECHANGELOG"));
            connection.setAutoCommit(false);
            insertClinicalRecord(connection, ehrId);
            insertOptionalAndIntegrationContent(connection, ehrId);
            insertDemographicRecord(connection);
            insertTypedOwners(connection, ehrId);
            insertVersionAndExtract(connection, ehrId);
            connection.commit();
        }

        migrate(url, username, password);
        try (Connection connection = DriverManager.getConnection(url, username, password)) {
            assertEquals(MIGRATION_COUNT, count(connection, "DATABASECHANGELOG"));
            assertEquals(1, count(connection, "oe_ehr"));
            try (var statement = connection.createStatement();
                 var result = statement.executeQuery("SELECT definition FROM oe_archetype")) {
                assertTrue(result.next());
                assertEquals(archetypeDefinition(), result.getString(1));
            }
            try (PreparedStatement query = connection.prepareStatement("""
                    SELECT v.magnitude, v.units, v.canonical_payload
                    FROM oe_composition c
                    JOIN oe_entry e ON e.composition_id = c.id
                    JOIN oe_history h ON h.entry_id = e.id
                    JOIN oe_event ev ON ev.history_id = h.id
                    JOIN oe_locatable tree ON tree.parent_id = ev.id
                    JOIN oe_locatable node ON node.parent_id = tree.id
                    JOIN oe_element el ON el.id = node.id
                    JOIN oe_data_value v ON v.id = el.value_id
                    WHERE c.ehr_id = ?
                    """)) {
                query.setString(1, ehrId);
                try (ResultSet result = query.executeQuery()) {
                    assertTrue(result.next());
                    assertEquals(0, result.getBigDecimal(1).compareTo(new java.math.BigDecimal("120")));
                    assertEquals("mm[Hg]", result.getString(2));
                    assertTrue(result.getString(3).contains("DV_QUANTITY"));
                }
            }
            assertInvalidWritesRejected(connection);
            assertVisitQueries(connection, ehrId);
            assertHardenedWritesRejected(connection);
        }

        try (Connection connection = DriverManager.getConnection(url, username, password);
             var resources = new ClassLoaderResourceAccessor();
             var liquibase = new Liquibase("db/changelog/db.changelog-master.xml", resources,
                     DatabaseFactory.getInstance()
                             .findCorrectDatabaseImplementation(new JdbcConnection(connection)))) {
            liquibase.rollback(MIGRATION_COUNT, new Contexts(), new LabelExpression());
            assertEquals(0, count(connection, "DATABASECHANGELOG"));
            try (ResultSet tables = connection.getMetaData().getTables(
                    connection.getCatalog(), connection.getSchema(), "%", new String[]{"TABLE"})) {
                while (tables.next()) {
                    assertTrue(!tables.getString("TABLE_NAME").toLowerCase(java.util.Locale.ROOT)
                            .startsWith("oe_"), "Rollback must remove the application tables");
                }
            }
        }
        migrate(url, username, password);
        try (Connection connection = DriverManager.getConnection(url, username, password)) {
            assertEquals(MIGRATION_COUNT, count(connection, "DATABASECHANGELOG"));
            assertEquals(0, count(connection, "oe_ehr"));
        }
    }

    @Test
    void upgradesPopulatedOriginalSchemaAndReversesOnlyTheNewMigrations() throws Exception {
        String url = "jdbc:h2:file:" + directory.resolve("upgrade") + ";DB_CLOSE_ON_EXIT=FALSE";
        String ehrId = UUID.randomUUID().toString();
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             var resources = new ClassLoaderResourceAccessor();
             var liquibase = new Liquibase("db/changelog/db.changelog-master.xml", resources,
                     DatabaseFactory.getInstance()
                             .findCorrectDatabaseImplementation(new JdbcConnection(connection)))) {
            liquibase.update(32, new Contexts(), new LabelExpression());
            insertClinicalRecord(connection, ehrId);
            insertOptionalAndIntegrationContent(connection, ehrId);
            insertDemographicRecord(connection);
            insertTypedOwners(connection, ehrId);
            connection.commit();
        }

        migrate(url, "sa", "");
        try (Connection connection = DriverManager.getConnection(url, "sa", "")) {
            assertEquals(MIGRATION_COUNT, count(connection, "DATABASECHANGELOG"));
            assertVisitQueries(connection, ehrId);
            assertHardenedWritesRejected(connection);
        }
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             var resources = new ClassLoaderResourceAccessor();
             var liquibase = new Liquibase("db/changelog/db.changelog-master.xml", resources,
                     DatabaseFactory.getInstance()
                             .findCorrectDatabaseImplementation(new JdbcConnection(connection)))) {
            liquibase.rollback(MIGRATION_COUNT - 32, new Contexts(), new LabelExpression());
            assertEquals(32, count(connection, "DATABASECHANGELOG"));
            execute(connection, "UPDATE oe_entry SET entry_type = 'EVALUATION' WHERE id = 'observation'");
            execute(connection, "UPDATE oe_entry SET entry_type = 'OBSERVATION' WHERE id = 'observation'");
            assertVisitQueries(connection, ehrId);
        }
        migrate(url, "sa", "");
        try (Connection connection = DriverManager.getConnection(url, "sa", "")) {
            assertEquals(MIGRATION_COUNT, count(connection, "DATABASECHANGELOG"));
            assertVisitQueries(connection, ehrId);
        }
    }

    private void migrate(String url, String username, String password) {
        try (var context = SpringApplication.run(MigrationApplication.class,
                "--spring.datasource.url=" + url,
                "--spring.datasource.username=" + username,
                "--spring.datasource.password=" + password,
                "--spring.liquibase.enabled=true",
                "--spring.liquibase.change-log=classpath:db/changelog/db.changelog-master.xml",
                "--spring.main.web-application-type=none",
                "--logging.level.root=WARN")) {
            assertNotNull(context.getBean(javax.sql.DataSource.class));
        }
    }

    private void insertClinicalRecord(Connection connection, String ehrId) throws SQLException {
        execute(connection, "INSERT INTO oe_ehr (ehr_id, uid_value, system_id, time_created) VALUES (?, ?, ?, ?)",
                ehrId, ehrId, "test-system", "2026-01-01T10:00:00+02:00");
        execute(connection, """
                INSERT INTO oe_archetype
                (archetype_id, rm_type, rm_version, adl_version, original_language, concept, definition)
                VALUES ('openEHR-EHR-COMPOSITION.test.v1', 'COMPOSITION', '1.1.0', '1.4', 'en', 'Test', ?)
                """, archetypeDefinition());
        execute(connection, """
                INSERT INTO oe_template
                (template_key, template_id, template_version, root_archetype_id, format, definition)
                VALUES ('template', 'test', '1', 'openEHR-EHR-COMPOSITION.test.v1', 'OPT_XML', 'test fixture')
                """);
        locatable(connection, "status", null, ehrId, "EHR_STATUS", null);
        execute(connection, """
                INSERT INTO oe_ehr_status (id, ehr_id, subject, is_queryable, is_modifiable)
                VALUES ('status', ?, '{"_type":"PARTY_SELF"}', TRUE, TRUE)
                """, ehrId);
        locatable(connection, "composition", null, ehrId, "COMPOSITION", null);
        execute(connection, """
                UPDATE oe_locatable SET archetype_id = 'openEHR-EHR-COMPOSITION.test.v1',
                template_key = 'template' WHERE id = 'composition'
                """);
        execute(connection, """
                INSERT INTO oe_composition
                (id, ehr_id, language, territory, category_code, category_value, composer)
                VALUES ('composition', ?, 'en', 'GB', '433', 'event', '{"_type":"PARTY_IDENTIFIED","name":"Clinician"}')
                """, ehrId);
        execute(connection, """
                INSERT INTO oe_event_context
                (id, composition_id, start_time, location, setting_code, setting_value)
                VALUES ('context', 'composition', '2026-01-01T10:00:00+02:00', 'Clinic', '238', 'other care')
                """);
        locatable(connection, "observation", "composition", ehrId, "OBSERVATION", "content");
        execute(connection, """
                INSERT INTO oe_entry (id, composition_id, entry_type, language, encoding, subject)
                VALUES ('observation', 'composition', 'OBSERVATION', 'en', 'UTF-8', '{"_type":"PARTY_SELF"}')
                """);
        locatable(connection, "history", "observation", ehrId, "HISTORY", "data");
        execute(connection, """
                INSERT INTO oe_history (id, entry_id, origin)
                VALUES ('history', 'observation', '2026-01-01T10:00:00+02:00')
                """);
        locatable(connection, "event", "history", ehrId, "POINT_EVENT", "events");
        execute(connection, """
                INSERT INTO oe_event (id, history_id, event_type, time_value)
                VALUES ('event', 'history', 'POINT_EVENT', '2026-01-01T10:00:00+02:00')
                """);
        locatable(connection, "tree", "event", ehrId, "ITEM_TREE", "data");
        execute(connection, "INSERT INTO oe_item_structure (id, structure_type) VALUES ('tree', 'ITEM_TREE')");
        locatable(connection, "systolic", "tree", ehrId, "ELEMENT", "items");
        execute(connection, "UPDATE oe_locatable SET archetype_node_id = 'at0004' WHERE id = 'systolic'");
        String payload = """
                {"_type":"DV_QUANTITY","magnitude":120,"units":"mm[Hg]","precision":0}
                """;
        execute(connection, """
                INSERT INTO oe_data_value (id, rm_type, canonical_payload, magnitude, units)
                VALUES ('quantity', 'DV_QUANTITY', ?, 120, 'mm[Hg]')
                """, payload);
        execute(connection, "INSERT INTO oe_element (id, value_id) VALUES ('systolic', 'quantity')");
        locatable(connection, "missing", "tree", ehrId, "ELEMENT", "items", 1);
        execute(connection, """
                INSERT INTO oe_element (id, null_flavour_code, null_flavour_value)
                VALUES ('missing', '253', 'unknown')
                """);
    }

    private void insertVersionAndExtract(Connection connection, String ehrId) throws SQLException {
        execute(connection, """
                INSERT INTO oe_contribution (id, uid_value, ehr_id, audit)
                VALUES ('contribution', 'contribution-uid', ?, '{"system_id":"test-system"}')
                """, ehrId);
        execute(connection, """
                INSERT INTO oe_versioned_object (id, uid_value, ehr_id, object_type, owner_ref, time_created)
                VALUES ('versioned', 'composition-uid', ?, 'COMPOSITION', '{}', '2026-01-01T08:00:00Z')
                """, ehrId);
        execute(connection, """
                INSERT INTO oe_version (id, versioned_object_id, version_uid, version_type, contribution_id,
                data_id, lifecycle_state_code, commit_audit, canonical_payload)
                VALUES ('version', 'versioned', 'composition-uid::test-system::1', 'ORIGINAL_VERSION',
                'contribution', 'composition', '532', '{}', '{"_type":"ORIGINAL_VERSION"}')
                """);
        locatable(connection, "extract", null, ehrId, "EXTRACT", null);
        execute(connection, """
                INSERT INTO oe_extract (id, time_created, system_id, canonical_payload)
                VALUES ('extract', '2026-01-01T08:00:00Z', 'test-system', '{"_type":"EXTRACT"}')
                """);
        locatable(connection, "chapter", "extract", ehrId, "EXTRACT_ENTITY_CHAPTER", "chapters");
        execute(connection, """
                INSERT INTO oe_extract_chapter (id, extract_id, canonical_payload)
                VALUES ('chapter', 'extract', '{"_type":"EXTRACT_ENTITY_CHAPTER"}')
                """);
        execute(connection, """
                INSERT INTO oe_extract_content
                (id, chapter_id, content_type, versioned_object_id, ordinal, canonical_payload)
                VALUES ('content', 'chapter', 'X_VERSIONED_COMPOSITION', 'versioned', 0,
                '{"_type":"X_VERSIONED_COMPOSITION"}')
                """);
    }

    private void insertDemographicRecord(Connection connection) throws SQLException {
        locatable(connection, "person", null, null, "PERSON", null);
        execute(connection, """
                INSERT INTO oe_party (id, party_type, type_value)
                VALUES ('person', 'PERSON', '{"_type":"DV_TEXT","value":"Person"}')
                """);
        locatable(connection, "identity", "person", null, "PARTY_IDENTITY", "identities");
        locatable(connection, "identity-details", "identity", null, "ITEM_TREE", "details");
        execute(connection, """
                INSERT INTO oe_item_structure (id, structure_type) VALUES ('identity-details', 'ITEM_TREE')
                """);
        execute(connection, """
                INSERT INTO oe_party_identity (id, party_id, details_id)
                VALUES ('identity', 'person', 'identity-details')
                """);
    }

    private void assertInvalidWritesRejected(Connection connection) throws SQLException {
        assertThrows(SQLException.class, () -> execute(connection, """
                INSERT INTO oe_composition
                (id, ehr_id, language, territory, category_code, category_value, composer)
                VALUES ('orphan', 'nonexistent', 'en', 'GB', '433', 'event', '{}')
                """));
        assertThrows(SQLException.class, () -> execute(connection, """
                UPDATE oe_element SET null_flavour_code = '253', null_flavour_value = 'unknown'
                WHERE id = 'systolic'
                """));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_element SET null_flavour_code = NULL WHERE id = 'missing'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_entry SET entry_type = 'NOT_AN_ENTRY' WHERE id = 'observation'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_entry SET entry_type = 'INSTRUCTION' WHERE id = 'observation'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_entry SET subject = NULL WHERE id = 'observation'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_event SET event_type = 'INTERVAL_EVENT' WHERE id = 'event'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_locatable SET ordinal = -1 WHERE id = 'systolic'"));
        assertThrows(SQLException.class, () -> execute(connection, """
                INSERT INTO oe_template
                (template_key, template_id, template_version, root_archetype_id, format, definition)
                VALUES ('duplicate', 'test', '1', 'openEHR-EHR-COMPOSITION.test.v1', 'OPT_XML', 'fixture')
                """));
        assertThrows(SQLException.class, () -> execute(connection, """
                INSERT INTO oe_participation (id, performer, function_value, mode_value)
                VALUES ('ownerless', '{}', '{}', '{}')
                """));
        assertThrows(SQLException.class, () -> execute(connection,
                "DELETE FROM oe_ehr"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_extract SET sequence_nr = 0 WHERE id = 'extract'"));
    }

    private void locatable(Connection connection, String id, String parent, String ehrId,
                           String type, String attribute) throws SQLException {
        locatable(connection, id, parent, ehrId, type, attribute, 0);
    }

    private void locatable(Connection connection, String id, String parent, String ehrId,
                           String type, String attribute, int ordinal) throws SQLException {
        execute(connection, """
                INSERT INTO oe_locatable
                (id, parent_id, ehr_id, rm_type, archetype_node_id, name_value, attribute_name, ordinal)
                VALUES (?, ?, ?, ?, 'at0000', ?, ?, ?)
                """, id, parent, ehrId, type, id, attribute, Integer.toString(ordinal));
    }

    private void execute(Connection connection, String sql, String... values) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) {
                statement.setString(i + 1, values[i]);
            }
            statement.executeUpdate();
        }
    }

    private int count(Connection connection, String table) throws SQLException {
        try (var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            assertTrue(result.next());
            return result.getInt(1);
        }
    }

    private String archetypeDefinition() {
        return "archetype fixture\n".repeat(8192);
    }

    private void insertOptionalAndIntegrationContent(Connection connection, String ehrId) throws SQLException {
        locatable(connection, "generic", "composition", ehrId, "GENERIC_ENTRY", "content", 1);
        execute(connection, """
                INSERT INTO oe_entry (id, composition_id, entry_type)
                VALUES ('generic', 'composition', 'GENERIC_ENTRY')
                """);
        locatable(connection, "generic-data", "generic", ehrId, "ITEM_TREE", "data");
        execute(connection, """
                INSERT INTO oe_item_structure (id, structure_type) VALUES ('generic-data', 'ITEM_TREE')
                """);
        execute(connection, """
                INSERT INTO oe_participation (id, entry_id, performer, function_value)
                VALUES ('participation', 'observation', '{}', '{}')
                """);
    }

    private void insertTypedOwners(Connection connection, String ehrId) throws SQLException {
        locatable(connection, "instruction", "composition", ehrId, "INSTRUCTION", "content", 2);
        execute(connection, """
                INSERT INTO oe_entry (id, composition_id, entry_type, language, encoding, subject, narrative)
                VALUES ('instruction', 'composition', 'INSTRUCTION', 'en', 'UTF-8', '{}', '{"value":"Monitor"}')
                """);
        locatable(connection, "activity", "instruction", ehrId, "ACTIVITY", "activities");
        execute(connection, """
                INSERT INTO oe_activity (id, instruction_id, timing, action_archetype_id)
                VALUES ('activity', 'instruction', '{}', 'openEHR-EHR-ACTION.test.v1')
                """);
        locatable(connection, "role", null, null, "ROLE", null);
        execute(connection, """
                INSERT INTO oe_party (id, party_type, type_value, performer_ref)
                VALUES ('role', 'ROLE', '{"value":"Clinician"}', '{}')
                """);
        locatable(connection, "capability", "role", null, "CAPABILITY", "capabilities");
        locatable(connection, "credentials", "capability", null, "ITEM_TREE", "credentials");
        execute(connection, """
                INSERT INTO oe_item_structure (id, structure_type) VALUES ('credentials', 'ITEM_TREE')
                """);
        execute(connection, """
                INSERT INTO oe_capability (id, role_id, credentials_id)
                VALUES ('capability', 'role', 'credentials')
                """);
    }

    private void assertHardenedWritesRejected(Connection connection) throws SQLException {
        execute(connection, """
                INSERT INTO oe_ehr (ehr_id, uid_value, system_id, time_created)
                VALUES ('other-ehr', 'other-ehr-uid', 'test-system', '2026-01-01T08:00:00Z')
                """);
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_composition SET ehr_id = 'other-ehr' WHERE id = 'composition'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_ehr_status SET ehr_id = 'other-ehr' WHERE id = 'status'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_locatable SET ehr_id = 'other-ehr' WHERE id = 'systolic'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_locatable SET parent_id = id WHERE id = 'systolic'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_locatable SET attribute_name = NULL WHERE id = 'systolic'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_locatable SET attribute_name = ' ' WHERE id = 'systolic'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_locatable SET ordinal = 0 WHERE id = 'missing'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_entry SET entry_type = 'EVALUATION' WHERE id = 'observation'"));
        assertThrows(SQLException.class, () -> execute(connection, """
                UPDATE oe_event SET event_type = 'INTERVAL_EVENT', width_value = 'PT1M', math_function = '{}'
                WHERE id = 'event'
                """));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_item_structure SET structure_type = 'ITEM_LIST' WHERE id = 'tree'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_party SET party_type = 'AGENT' WHERE id = 'person'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_locatable SET rm_type = 'SECTION' WHERE id = 'composition'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_composition SET rm_type = 'SECTION' WHERE id = 'composition'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_history SET entry_id = 'instruction' WHERE id = 'history'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_activity SET instruction_id = 'observation' WHERE id = 'activity'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_activity SET owner_entry_type = 'OBSERVATION' WHERE id = 'activity'"));
        assertThrows(SQLException.class, () -> execute(connection,
                "UPDATE oe_capability SET role_id = 'person' WHERE id = 'capability'"));
    }

    private void assertVisitQueries(Connection connection, String ehrId) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement("""
                SELECT c.id, x.location FROM oe_composition c
                LEFT JOIN oe_event_context x ON x.composition_id = c.id
                WHERE c.ehr_id = ? AND c.category_code = '433'
                """)) {
            query.setString(1, ehrId);
            try (ResultSet result = query.executeQuery()) {
                assertTrue(result.next());
                assertEquals("composition", result.getString(1));
                assertEquals("Clinic", result.getString(2));
                assertTrue(!result.next());
            }
        }
        try (PreparedStatement query = connection.prepareStatement("""
                SELECT id FROM oe_locatable WHERE ehr_id = ? AND archetype_id = ?
                """)) {
            query.setString(1, ehrId);
            query.setString(2, "openEHR-EHR-COMPOSITION.test.v1");
            try (ResultSet result = query.executeQuery()) {
                assertTrue(result.next());
                assertEquals("composition", result.getString(1));
                assertTrue(!result.next());
            }
        }
        try (var statement = connection.createStatement();
             var result = statement.executeQuery("""
                     SELECT e.id FROM oe_entry e
                     JOIN oe_locatable n ON n.id = e.id
                     WHERE e.composition_id = 'composition'
                     AND e.entry_type IN ('OBSERVATION', 'EVALUATION', 'INSTRUCTION', 'ACTION')
                     """)) {
            var entries = new HashSet<String>();
            while (result.next()) {
                entries.add(result.getString(1));
            }
            assertEquals(Set.of("observation", "instruction"), entries);
        }
        try (var statement = connection.createStatement();
             var result = statement.executeQuery("""
                     SELECT n.id, e.null_flavour_code, v.canonical_payload FROM oe_locatable n
                     LEFT JOIN oe_element e ON e.id = n.id
                     LEFT JOIN oe_data_value v ON v.id = e.value_id
                     WHERE n.parent_id = 'tree' AND n.attribute_name = 'items' ORDER BY n.ordinal
                     """)) {
            assertTrue(result.next());
            assertEquals("systolic", result.getString(1));
            assertNull(result.getString(2));
            assertTrue(result.getString(3).contains("DV_QUANTITY"));
            assertTrue(result.next());
            assertEquals("missing", result.getString(1));
            assertEquals("253", result.getString(2));
            assertNull(result.getString(3));
            assertTrue(!result.next());
        }
        try (var statement = connection.createStatement();
             var result = statement.executeQuery("""
                     SELECT n.id, v.magnitude, v.units FROM oe_locatable n
                     JOIN oe_element e ON e.id = n.id
                     JOIN oe_data_value v ON v.id = e.value_id
                     WHERE n.parent_id = 'tree' AND n.archetype_node_id = 'at0004'
                     """)) {
            assertTrue(result.next());
            assertEquals("systolic", result.getString(1));
            assertEquals(120, result.getBigDecimal(2).intValueExact());
            assertEquals("mm[Hg]", result.getString(3));
            assertTrue(!result.next());
        }
    }
}
