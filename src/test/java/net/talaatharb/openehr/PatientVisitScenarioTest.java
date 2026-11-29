package net.talaatharb.openehr;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.jdbc.core.RowMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class PatientVisitScenarioTest {

    private static final Logger LOG = LoggerFactory.getLogger(PatientVisitScenarioTest.class);

    private static final String COMPOSITION_ARCHETYPE = "openEHR-EHR-COMPOSITION.test_visit.v1";
    private static final String DIAGNOSIS_ARCHETYPE = "openEHR-EHR-EVALUATION.test_diagnosis.v1";
    private static final String TERMINOLOGY = "local.test";
    private static final String SUBJECT = "{\"_type\":\"PARTY_SELF\"}";
    private static final String CLINICIAN = "{\"_type\":\"PARTY_IDENTIFIED\",\"name\":\"Fixture clinician\"}";

    // The fixtures have complete, linear version histories; this is not a general branch resolver.
    private static final String LEAF_COMPOSITIONS = """
            WITH leaf_compositions AS (
                SELECT c.id, c.ehr_id, x.start_time
                FROM oe_composition c
                JOIN oe_event_context x ON x.composition_id = c.id
                JOIN oe_version v ON v.data_id = c.id
                JOIN oe_versioned_object o ON o.id = v.versioned_object_id AND o.ehr_id = c.ehr_id
                WHERE c.ehr_id = ? AND o.object_type = 'COMPOSITION' AND v.lifecycle_state_code = '532'
                  AND NOT EXISTS (
                      SELECT 1 FROM oe_version next_version
                      WHERE next_version.versioned_object_id = v.versioned_object_id
                        AND next_version.preceding_version_uid = v.version_uid
                  )
            )
            """;

    private static final Diagnosis DIABETES = new Diagnosis("type-2-diabetes", "Type 2 diabetes",
            "Reviewed longitudinal glucose and blood pressure measurements.");
    private static final Diagnosis HYPERTENSION = new Diagnosis("hypertension", "Hypertension",
            "Documented the existing condition for subsequent follow-up.");
    private static final Diagnosis ROUTINE = new Diagnosis("routine-examination", "Routine health examination",
            "Reviewed the history and recorded the clinician's routine-check assessment.");
    private static final Diagnosis RESPIRATORY = new Diagnosis("respiratory-illness", "Respiratory illness",
            "Historical assessment from an earlier acute visit.");
    private static final Diagnosis ANTENATAL = new Diagnosis("antenatal-follow-up", "Pregnancy follow-up",
            "Reviewed gestational age, maternal blood pressure and fetal heart rate.");

    private static final Scenario CHRONIC = new Scenario("Chronic care",
            "10000000-0000-0000-0000-000000000001",
            List.of(
                    visit("2026-01-10T09:00:00Z", DIABETES,
                            reading(Metric.SYSTOLIC, "150"), reading(Metric.HBA1C, "8.1")),
                    visit("2026-04-10T09:00:00Z", HYPERTENSION,
                            reading(Metric.SYSTOLIC, "144"), reading(Metric.HBA1C, "7.6"))),
            visit("2026-07-10T09:00:00Z", DIABETES,
                    reading(Metric.SYSTOLIC, "136"), reading(Metric.HBA1C, "7.0")));

    private static final Scenario ROUTINE_CHECK = new Scenario("Routine checkup",
            "10000000-0000-0000-0000-000000000002",
            List.of(
                    visit("2024-07-10T10:00:00Z", RESPIRATORY,
                            reading(Metric.SYSTOLIC, "122"), reading(Metric.PULSE, "78")),
                    visit("2025-07-10T10:00:00Z", ROUTINE,
                            reading(Metric.SYSTOLIC, "120"), reading(Metric.PULSE, "72"))),
            visit("2026-07-10T10:00:00Z", ROUTINE,
                    reading(Metric.SYSTOLIC, "118"), reading(Metric.PULSE, "68")));

    private static final Scenario PREGNANCY = new Scenario("Pregnancy follow-up",
            "10000000-0000-0000-0000-000000000003",
            List.of(
                    visit("2026-03-04T11:00:00Z", ANTENATAL,
                            reading(Metric.SYSTOLIC, "110"), reading(Metric.GESTATIONAL_AGE, "12"),
                            reading(Metric.FETAL_HEART_RATE, "150")),
                    visit("2026-04-29T11:00:00Z", ANTENATAL,
                            reading(Metric.SYSTOLIC, "112"), reading(Metric.GESTATIONAL_AGE, "20"),
                            reading(Metric.FETAL_HEART_RATE, "148"))),
            visit("2026-06-24T11:00:00Z", ANTENATAL,
                    reading(Metric.SYSTOLIC, "114"), reading(Metric.GESTATIONAL_AGE, "28"),
                    reading(Metric.FETAL_HEART_RATE, "146")));

    private static final List<Scenario> SCENARIOS = List.of(CHRONIC, ROUTINE_CHECK, PREGNANCY);

    @TempDir
    Path directory;

    private String url;

    @BeforeEach
    void createMigratedPatientCharts() throws Exception {
        url = "jdbc:h2:file:" + directory.resolve("patient-visits") + ";DB_CLOSE_ON_EXIT=FALSE";
        try (var context = SpringApplication.run(MigrationApplication.class,
                "--spring.datasource.url=" + url, "--spring.datasource.username=sa",
                "--spring.datasource.password=", "--spring.liquibase.enabled=true",
                "--spring.liquibase.change-log=classpath:db/changelog/db.changelog-master.xml",
                "--spring.main.web-application-type=none", "--logging.level.root=WARN",
                "--logging.level." + PatientVisitScenarioTest.class.getName() + "=INFO")) {
            assertNotNull(context.getBean(DataSource.class));
            LOG.info("[Setup] Migrated a fresh H2 file database; preparing synthetic patient charts");
        }
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            registerArchetype(connection, COMPOSITION_ARCHETYPE, "COMPOSITION", "Synthetic visit");
            registerArchetype(connection, DIAGNOSIS_ARCHETYPE, "EVALUATION", "Synthetic diagnosis");
            for (Metric metric : Metric.values()) {
                registerArchetype(connection, metric.archetype(), "OBSERVATION", metric.label);
            }
            execute(connection, """
                    INSERT INTO oe_template
                    (template_key, template_id, template_version, root_archetype_id, format, definition)
                    VALUES ('visit-template', 'test-patient-visit', '1', ?, 'TEST_FIXTURE', 'Synthetic fixture')
                    """, COMPOSITION_ARCHETYPE);
            for (Scenario scenario : SCENARIOS) {
                String ehrId = createPatient(connection, scenario);
                Visit first = scenario.history.getFirst();
                var previousReadings = new ArrayList<>(first.readings);
                Reading firstReading = previousReadings.getFirst();
                previousReadings.set(0, new Reading(firstReading.metric,
                        firstReading.magnitude.add(BigDecimal.ONE)));
                Snapshot superseded = writeVisit(connection, ehrId,
                        new Visit(first.time, previousReadings, first.diagnosis), null);
                writeVisit(connection, ehrId, first, superseded);
                writeVisit(connection, ehrId, scenario.history.get(1), null);
            }
            connection.commit();
            LOG.info("[Setup] Committed {} patient charts, including superseded historical snapshots", SCENARIOS.size());
        }
    }

    @Test
    void chronicPatientHistorySupportsNewMeasurementsAndDiagnosis() throws Exception {
        conductVisit(CHRONIC);
    }

    @Test
    void routineCheckupReviewsPastIllnessAndRecordsCurrentAssessment() throws Exception {
        conductVisit(ROUTINE_CHECK);
    }

    @Test
    void pregnancyFollowUpReviewsMaternalAndFetalTrendsAndRecordsAssessment() throws Exception {
        conductVisit(PREGNANCY);
    }

    private void conductVisit(Scenario scenario) throws Exception {
        LOG.info("[{}] Starting patient visit scenario", scenario.name);
        String ehrId;
        try (Connection connection = open()) {
            LOG.info("[{}] Step 1: Look up the selected patient by public EHR UID", scenario.name);
            ehrId = patientId(connection, scenario);
            Visit first = scenario.history.getFirst();
            LOG.info("[{}] Step 2: Review history through {}; exclude later visits and superseded snapshots",
                    scenario.name, first.time);
            assertChart(connection, ehrId, first.time, List.of(first));
            LOG.info("[{}] Step 3: Review all {} prior visits and measurement trends before today's visit",
                    scenario.name, scenario.history.size());
            assertChart(connection, ehrId, scenario.today.time, scenario.history);
        }

        Snapshot recorded;
        try (Connection writer = open()) {
            LOG.info("[{}] Step 4: Begin a transaction and record today's visit at {}", scenario.name, scenario.today.time);
            writer.setAutoCommit(false);
            recorded = writeVisit(writer, ehrId, scenario.today, null);
            for (Reading reading : scenario.today.readings) {
                LOG.info("[{}] Staged observation: {} = {} {}", scenario.name,
                        reading.metric.label, reading.magnitude.toPlainString(), reading.metric.units);
            }
            LOG.info("[{}] Staged clinician evaluation/diagnosis: {} ({})", scenario.name,
                    scenario.today.diagnosis.label, scenario.today.diagnosis.code);
            var visits = new ArrayList<>(scenario.history);
            visits.add(scenario.today);
            LOG.info("[{}] Step 5: Query the writer's chart and verify the new observations and diagnosis",
                    scenario.name);
            assertChart(writer, ehrId, scenario.today.time, visits);
            try (Connection otherSession = open()) {
                LOG.info("[{}] Step 6: Confirm another session still sees only committed history", scenario.name);
                assertChart(otherSession, ehrId, scenario.today.time, scenario.history);
            }
            LOG.info("[{}] Step 7: Commit the complete visit", scenario.name);
            writer.commit();
        }

        try (Connection connection = open()) {
            LOG.info("[{}] Step 8: Reopen the database connection and verify the persisted chart", scenario.name);
            var visits = new ArrayList<>(scenario.history);
            visits.add(scenario.today);
            assertChart(connection, ehrId, scenario.today.time, visits);
            LOG.info("[{}] Step 9: Verify {} OBSERVATION entries and one EVALUATION entry",
                    scenario.name, scenario.today.readings.size());
            List<String> entryTypes = query(connection, """
                    SELECT entry_type FROM oe_entry WHERE composition_id = ?
                    """, (row, number) -> row.getString(1), recorded.compositionId);
            assertEquals(scenario.today.readings.size(),
                    entryTypes.stream().filter("OBSERVATION"::equals).count());
            assertEquals(1, entryTypes.stream().filter("EVALUATION"::equals).count());
            assertEquals(scenario.today.readings.size() + 1, entryTypes.size());
            LOG.info("[{}] Step 10: Confirm the other patients' charts are unchanged", scenario.name);
            for (Scenario other : SCENARIOS) {
                if (!other.equals(scenario)) {
                    LOG.info("[{}] Checking patient isolation against {}", scenario.name, other.name);
                    Instant cutoff = scenario.today.time.isAfter(other.today.time)
                            ? scenario.today.time : other.today.time;
                    assertChart(connection, patientId(connection, other), cutoff, other.history);
                }
            }
            LOG.info("[{}] Scenario completed successfully", scenario.name);
        }
    }

    private void assertChart(Connection connection, String ehrId, Instant cutoff, List<Visit> expected)
            throws SQLException {
        List<Assessment> assessments = query(connection, LEAF_COMPOSITIONS + """
                SELECT c.start_time, d.code_string, d.text_value, note.text_value, d.canonical_payload
                FROM leaf_compositions c
                JOIN oe_entry e ON e.composition_id = c.id AND e.entry_type = 'EVALUATION'
                JOIN oe_locatable root ON root.id = e.id AND root.ehr_id = c.ehr_id
                JOIN oe_locatable tree ON tree.parent_id = root.id AND tree.attribute_name = 'data'
                JOIN oe_locatable finding ON finding.parent_id = tree.id AND finding.archetype_node_id = 'at0002'
                JOIN oe_element diagnosis_element ON diagnosis_element.id = finding.id
                JOIN oe_data_value d ON d.id = diagnosis_element.value_id
                JOIN oe_locatable assessment ON assessment.parent_id = tree.id AND assessment.archetype_node_id = 'at0003'
                JOIN oe_element note_element ON note_element.id = assessment.id
                JOIN oe_data_value note ON note.id = note_element.value_id
                WHERE c.start_time <= ? AND root.archetype_id = ? AND d.terminology_id = ?
                ORDER BY c.start_time
                """, (row, number) -> new Assessment(Instant.parse(row.getString(1)), row.getString(2),
                row.getString(3), row.getString(4), row.getString(5)),
                ehrId, cutoff.toString(), DIAGNOSIS_ARCHETYPE, TERMINOLOGY);
        assertEquals(expected.stream().map(visit -> new Assessment(visit.time, visit.diagnosis.code,
                visit.diagnosis.label, visit.diagnosis.note, diagnosisPayload(visit.diagnosis))).toList(),
                assessments, "Only this patient's selected diagnosis snapshots should appear");

        for (Metric metric : Metric.values()) {
            List<Measurement> measurements = query(connection, LEAF_COMPOSITIONS + """
                    SELECT ev.time_value, dv.magnitude, dv.units, dv.canonical_payload
                    FROM leaf_compositions c
                    JOIN oe_entry e ON e.composition_id = c.id AND e.entry_type = 'OBSERVATION'
                    JOIN oe_locatable root ON root.id = e.id AND root.ehr_id = c.ehr_id
                    JOIN oe_history h ON h.entry_id = e.id
                    JOIN oe_locatable history_node ON history_node.id = h.id
                        AND history_node.parent_id = root.id AND history_node.attribute_name = 'data'
                    JOIN oe_event ev ON ev.history_id = h.id AND ev.event_type = 'POINT_EVENT'
                    JOIN oe_locatable tree ON tree.parent_id = ev.id AND tree.attribute_name = 'data'
                    JOIN oe_locatable n ON n.parent_id = tree.id AND n.archetype_node_id = 'at0001'
                    JOIN oe_element el ON el.id = n.id
                    JOIN oe_data_value dv ON dv.id = el.value_id AND dv.rm_type = 'DV_QUANTITY'
                    WHERE c.start_time <= ? AND ev.time_value <= ? AND root.archetype_id = ?
                    ORDER BY ev.time_value
                    """, (row, number) -> new Measurement(Instant.parse(row.getString(1)),
                    row.getBigDecimal(2).stripTrailingZeros(), row.getString(3), row.getString(4)),
                    ehrId, cutoff.toString(), cutoff.toString(), metric.archetype());
            List<Measurement> expectedReadings = expected.stream().flatMap(visit -> visit.readings.stream()
                    .filter(reading -> reading.metric == metric)
                    .map(reading -> new Measurement(visit.time, reading.magnitude.stripTrailingZeros(),
                            metric.units, quantityPayload(reading)))).toList();
            assertEquals(expectedReadings, measurements, "Patient-scoped trend for " + metric);
        }
    }

    private String createPatient(Connection connection, Scenario scenario) throws SQLException {
        String ehrId = UUID.randomUUID().toString();
        execute(connection, """
                INSERT INTO oe_ehr (ehr_id, uid_value, system_id, time_created) VALUES (?, ?, 'visit-tests', ?)
                """, ehrId, scenario.ehrUid, scenario.history.getFirst().time.toString());
        String status = node(connection, ehrId, null, "EHR_STATUS", "at0000",
                "EHR status", null, 0, null);
        execute(connection, """
                INSERT INTO oe_ehr_status (id, ehr_id, subject, is_queryable, is_modifiable)
                VALUES (?, ?, ?, TRUE, TRUE)
                """, status, ehrId, SUBJECT);
        return ehrId;
    }

    private String patientId(Connection connection, Scenario scenario) throws SQLException {
        List<String> ids = query(connection, "SELECT ehr_id FROM oe_ehr WHERE uid_value = ?",
                (row, number) -> row.getString(1), scenario.ehrUid);
        assertEquals(1, ids.size(), "Resolve " + scenario.name + " by public EHR UID");
        return ids.getFirst();
    }

    private Snapshot writeVisit(Connection connection, String ehrId, Visit visit, Snapshot preceding)
            throws SQLException {
        String time = visit.time.toString();
        String objectId = preceding == null ? UUID.randomUUID().toString() : preceding.objectId;
        int version = preceding == null ? 1 : preceding.version + 1;
        String versionUid = objectId + "::visit-tests::" + version;
        if (preceding == null) {
            String ehrUid = query(connection, "SELECT uid_value FROM oe_ehr WHERE ehr_id = ?",
                    (row, number) -> row.getString(1), ehrId).getFirst();
            execute(connection, """
                    INSERT INTO oe_versioned_object (id, uid_value, ehr_id, object_type, owner_ref, time_created)
                    VALUES (?, ?, ?, 'COMPOSITION', ?, ?)
                    """, objectId, objectId, ehrId,
                    "{\"id\":{\"value\":\"" + ehrUid + "\"},\"namespace\":\"local\",\"type\":\"EHR\"}", time);
        }
        String composition = node(connection, ehrId, null, "COMPOSITION", COMPOSITION_ARCHETYPE,
                "Patient visit", null, 0, COMPOSITION_ARCHETYPE);
        execute(connection, "UPDATE oe_locatable SET uid_value = ?, template_key = 'visit-template' WHERE id = ?",
                versionUid, composition);
        execute(connection, """
                INSERT INTO oe_composition
                (id, ehr_id, language, territory, category_code, category_value, composer)
                VALUES (?, ?, 'en', 'GB', '433', 'event', ?)
                """, composition, ehrId, CLINICIAN);
        execute(connection, """
                INSERT INTO oe_event_context
                (id, composition_id, start_time, location, setting_code, setting_value)
                VALUES (?, ?, ?, 'Outpatient clinic', '238', 'other care')
                """, UUID.randomUUID().toString(), composition, time);
        for (int ordinal = 0; ordinal < visit.readings.size(); ordinal++) {
            writeObservation(connection, ehrId, composition, visit.readings.get(ordinal), time, ordinal);
        }
        writeDiagnosis(connection, ehrId, composition, visit.diagnosis, visit.readings.size());
        String contribution = UUID.randomUUID().toString();
        String audit = "{\"system_id\":\"visit-tests\",\"time_committed\":{\"value\":\"" + time + "\"}}";
        execute(connection, "INSERT INTO oe_contribution (id, uid_value, ehr_id, audit) VALUES (?, ?, ?, ?)",
                contribution, contribution, ehrId, audit);
        execute(connection, """
                INSERT INTO oe_version (id, versioned_object_id, version_uid, version_type,
                preceding_version_uid, contribution_id, data_id, lifecycle_state_code, commit_audit, canonical_payload)
                VALUES (?, ?, ?, 'ORIGINAL_VERSION', ?, ?, ?, '532', ?, ?)
                """, UUID.randomUUID().toString(), objectId, versionUid,
                preceding == null ? null : preceding.versionUid, contribution, composition, audit,
                "{\"_type\":\"ORIGINAL_VERSION\",\"uid\":{\"value\":\"" + versionUid + "\"}}");
        return new Snapshot(composition, objectId, versionUid, version);
    }

    private void writeObservation(Connection connection, String ehrId, String composition, Reading reading,
                                  String time, int ordinal) throws SQLException {
        String observation = node(connection, ehrId, composition, "OBSERVATION", reading.metric.archetype(),
                reading.metric.label, "content", ordinal, reading.metric.archetype());
        entry(connection, observation, composition, "OBSERVATION");
        String history = node(connection, ehrId, observation, "HISTORY", "at0001", "History", "data", 0, null);
        execute(connection, "INSERT INTO oe_history (id, entry_id, origin) VALUES (?, ?, ?)",
                history, observation, time);
        String event = node(connection, ehrId, history, "POINT_EVENT", "at0002", "Measurement", "events", 0, null);
        execute(connection, "INSERT INTO oe_event (id, history_id, event_type, time_value) VALUES (?, ?, 'POINT_EVENT', ?)",
                event, history, time);
        String tree = tree(connection, ehrId, event);
        String value = UUID.randomUUID().toString();
        execute(connection, """
                INSERT INTO oe_data_value (id, rm_type, canonical_payload, magnitude, units)
                VALUES (?, 'DV_QUANTITY', ?, ?, ?)
                """, value, quantityPayload(reading), reading.magnitude, reading.metric.units);
        element(connection, ehrId, tree, "at0001", reading.metric.label, 0, value);
    }

    private void writeDiagnosis(Connection connection, String ehrId, String composition, Diagnosis diagnosis,
                                int ordinal) throws SQLException {
        String evaluation = node(connection, ehrId, composition, "EVALUATION", DIAGNOSIS_ARCHETYPE,
                "Diagnosis", "content", ordinal, DIAGNOSIS_ARCHETYPE);
        entry(connection, evaluation, composition, "EVALUATION");
        String tree = tree(connection, ehrId, evaluation);
        String value = UUID.randomUUID().toString();
        execute(connection, """
                INSERT INTO oe_data_value (id, rm_type, canonical_payload, text_value, terminology_id, code_string)
                VALUES (?, 'DV_CODED_TEXT', ?, ?, ?, ?)
                """, value, diagnosisPayload(diagnosis), diagnosis.label, TERMINOLOGY, diagnosis.code);
        element(connection, ehrId, tree, "at0002", "Diagnosis", 0, value);
        String note = UUID.randomUUID().toString();
        execute(connection, """
                INSERT INTO oe_data_value (id, rm_type, canonical_payload, text_value)
                VALUES (?, 'DV_TEXT', ?, ?)
                """, note, "{\"_type\":\"DV_TEXT\",\"value\":\"" + diagnosis.note + "\"}", diagnosis.note);
        element(connection, ehrId, tree, "at0003", "Assessment", 1, note);
    }

    private void entry(Connection connection, String id, String composition, String type) throws SQLException {
        execute(connection, """
                INSERT INTO oe_entry (id, composition_id, entry_type, language, encoding, subject, provider)
                VALUES (?, ?, ?, 'en', 'UTF-8', ?, ?)
                """, id, composition, type, SUBJECT, CLINICIAN);
    }

    private String tree(Connection connection, String ehrId, String parent) throws SQLException {
        String tree = node(connection, ehrId, parent, "ITEM_TREE", "at0000", "Data", "data", 0, null);
        execute(connection, "INSERT INTO oe_item_structure (id, structure_type) VALUES (?, 'ITEM_TREE')", tree);
        return tree;
    }

    private void element(Connection connection, String ehrId, String parent, String code, String label,
                         int ordinal, String value) throws SQLException {
        String element = node(connection, ehrId, parent, "ELEMENT", code, label, "items", ordinal, null);
        execute(connection, "INSERT INTO oe_element (id, value_id) VALUES (?, ?)", element, value);
    }

    private String node(Connection connection, String ehrId, String parent, String type, String code,
                        String name, String attribute, int ordinal, String archetype) throws SQLException {
        String id = UUID.randomUUID().toString();
        execute(connection, """
                INSERT INTO oe_locatable
                (id, ehr_id, parent_id, rm_type, archetype_node_id, name_value, attribute_name, ordinal, archetype_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, ehrId, parent, type, code, name, attribute, ordinal, archetype);
        return id;
    }

    private void registerArchetype(Connection connection, String id, String type, String concept) throws SQLException {
        execute(connection, """
                INSERT INTO oe_archetype
                (archetype_id, rm_type, rm_version, adl_version, original_language, concept, definition)
                VALUES (?, ?, '1.1.0', '1.4', 'en', ?, 'Synthetic fixture, not a CKM archetype')
                """, id, type, concept);
    }

    private Connection open() throws SQLException {
        return DriverManager.getConnection(url, "sa", "");
    }

    private void execute(Connection connection, String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            statement.executeUpdate();
        }
    }

    private <T> List<T> query(Connection connection, String sql, RowMapper<T> mapper, Object... parameters)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            try (var rows = statement.executeQuery()) {
                var results = new ArrayList<T>();
                while (rows.next()) {
                    results.add(mapper.mapRow(rows, results.size()));
                }
                return results;
            }
        }
    }

    private static String quantityPayload(Reading reading) {
        return "{\"_type\":\"DV_QUANTITY\",\"magnitude\":" + reading.magnitude.toPlainString()
                + ",\"units\":\"" + reading.metric.units + "\"}";
    }

    private static String diagnosisPayload(Diagnosis diagnosis) {
        return "{\"_type\":\"DV_CODED_TEXT\",\"value\":\"" + diagnosis.label
                + "\",\"defining_code\":{\"terminology_id\":{\"value\":\"" + TERMINOLOGY
                + "\"},\"code_string\":\"" + diagnosis.code + "\"}}";
    }

    private static Reading reading(Metric metric, String magnitude) {
        return new Reading(metric, new BigDecimal(magnitude));
    }

    private static Visit visit(String time, Diagnosis diagnosis, Reading... readings) {
        return new Visit(Instant.parse(time), List.of(readings), diagnosis);
    }

    private enum Metric {
        SYSTOLIC("Systolic blood pressure", "mm[Hg]"),
        HBA1C("HbA1c", "%"),
        PULSE("Pulse", "/min"),
        GESTATIONAL_AGE("Gestational age", "wk"),
        FETAL_HEART_RATE("Fetal heart rate", "/min");

        private final String label;
        private final String units;

        Metric(String label, String units) {
            this.label = label;
            this.units = units;
        }

        private String archetype() {
            return "openEHR-EHR-OBSERVATION.test_" + name().toLowerCase(Locale.ROOT) + ".v1";
        }
    }

    private record Reading(Metric metric, BigDecimal magnitude) { }
    private record Diagnosis(String code, String label, String note) { }
    private record Visit(Instant time, List<Reading> readings, Diagnosis diagnosis) { }
    private record Scenario(String name, String ehrUid, List<Visit> history, Visit today) { }
    private record Snapshot(String compositionId, String objectId, String versionUid, int version) { }
    private record Measurement(Instant time, BigDecimal magnitude, String units, String payload) { }
    private record Assessment(Instant time, String code, String label, String note, String payload) { }
}
