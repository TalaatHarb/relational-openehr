package net.talaatharb.openehr;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.jdbc.core.RowMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PatientVisitScenarioTest {

    private static final Logger LOG = LoggerFactory.getLogger(PatientVisitScenarioTest.class);

    private static final String COMPOSITION_ARCHETYPE = "openEHR-EHR-COMPOSITION.test_visit.v1";
    private static final String DIAGNOSIS_ARCHETYPE = "openEHR-EHR-EVALUATION.test_diagnosis.v1";
    private static final String TERMINOLOGY = "local.test";
    private static final String SUBJECT = "{\"_type\":\"PARTY_SELF\"}";
    private static final String CLINICIAN = "{\"_type\":\"PARTY_IDENTIFIED\",\"name\":\"Fixture clinician\"}";

    private static final String LEAF_COMPOSITIONS = """
            WITH leaf_compositions AS (
                SELECT c.id, c.ehr_id, x.start_time_utc AS start_time
                FROM oe_current_composition c
                JOIN oe_event_context x ON x.composition_id = c.id
                WHERE c.ehr_id = ?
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

    @Test
    void rejectsWrongVisitOwnersAndFixedSubtypesBeforeAVisitIsSealed() throws Exception {
        LOG.info("[Ownership] Reject inconsistent draft graphs before any version seals them");
        try (Connection connection = open()) {
            String ehr = patientId(connection, CHRONIC);
            String otherEhr = patientId(connection, ROUTINE_CHECK);
            String first = draftComposition(connection, ehr, CHRONIC.today.time.toString(), null);
            String samePatientOtherVisit = draftComposition(connection, ehr, CHRONIC.today.time.toString(), null);
            String otherPatientVisit = draftComposition(connection, otherEhr, CHRONIC.today.time.toString(), null);
            String observation = node(connection, ehr, first, "OBSERVATION", Metric.SYSTOLIC.archetype(),
                    "Draft observation", "content", 0, Metric.SYSTOLIC.archetype());
            assertThrows(SQLException.class, () -> entry(connection, observation, samePatientOtherVisit, "OBSERVATION"));
            assertThrows(SQLException.class, () -> entry(connection, observation, otherPatientVisit, "OBSERVATION"));
            entry(connection, observation, first, "OBSERVATION");
            assertThrows(SQLException.class, () -> execute(connection, "INSERT INTO oe_cluster (id) VALUES (?)", observation));
            assertThrows(SQLException.class, () -> node(connection, null, first, "ELEMENT", "at0001",
                    "Missing EHR", "content", 1, null));
            assertThrows(SQLException.class, () -> execute(connection,
                    "UPDATE oe_locatable SET parent_id=?, attribute_name='items' WHERE id=?", observation, first));
            assertThrows(SQLException.class, () -> execute(connection,
                    "UPDATE oe_locatable SET root_id=? WHERE id=?", samePatientOtherVisit, observation));
            String section = node(connection, ehr, first, "SECTION", "at0000", "Examination", "content", 1, null);
            execute(connection, "INSERT INTO oe_section (id,composition_id) VALUES (?,?)", section, first);
            String nested = node(connection, ehr, section, "EVALUATION", DIAGNOSIS_ARCHETYPE,
                    "Nested assessment", "items", 0, DIAGNOSIS_ARCHETYPE);
            entry(connection, nested, first, "EVALUATION");
            assertThrows(SQLException.class, () -> execute(connection,
                    "UPDATE oe_section SET composition_id=? WHERE id=?", samePatientOtherVisit, section));
        }
    }

    @Test
    void correctsADiagnosisWithoutMutatingTheCommittedSnapshot() throws Exception {
        LOG.info("[Correction] Publish a successor; committed clinical content must remain immutable");
        Diagnosis correction = new Diagnosis("corrected-assessment", "Corrected assessment",
                "The clinician corrected the earlier assessment while retaining the original audit trail.");
        Visit first = CHRONIC.history.getFirst();
        Visit revised = new Visit(first.time, first.readings, correction);
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            String ehr = patientId(connection, CHRONIC);
            Snapshot original = currentSnapshot(connection, ehr, first.time);
            Snapshot successor = writeVisit(connection, ehr, revised, original);
            connection.commit();
            assertEquals(original.version + 1, successor.version);
            assertChart(connection, ehr, CHRONIC.today.time, List.of(revised, CHRONIC.history.get(1)));
            assertThrows(SQLException.class, () -> execute(connection,
                    "UPDATE oe_locatable SET name_value='Changed' WHERE id=?", original.compositionId));
            connection.rollback();
            assertThrows(SQLException.class, () -> execute(connection,
                    "UPDATE oe_data_value SET magnitude=0 WHERE id IN (SELECT e.value_id FROM oe_element e "
                            + "JOIN oe_locatable n ON n.id=e.id WHERE n.root_id=?)", original.compositionId));
            connection.rollback();
            assertThrows(SQLException.class, () -> node(connection, ehr, original.compositionId, "SECTION",
                    "at0000", "Late addition", "content", 99, null));
            connection.rollback();
            assertThrows(SQLException.class, () -> execute(connection,
                    "DELETE FROM oe_version WHERE version_uid=?", original.versionUid));
            connection.rollback();
            assertThrows(SQLException.class, () -> execute(connection,
                    "UPDATE oe_data_value SET canonical_payload='{}' WHERE id IN (SELECT e.value_id FROM oe_element e "
                            + "JOIN oe_locatable n ON n.id=e.id WHERE n.root_id=?)", original.compositionId));
            connection.rollback();
            assertThrows(SQLException.class, () -> execute(connection,
                    "DELETE FROM oe_locatable WHERE root_id=? AND rm_type='ELEMENT'", original.compositionId));
            connection.rollback();
            assertEquals(List.of(DIABETES.label), query(connection, """
                    SELECT v.text_value FROM oe_entry e
                    JOIN oe_locatable tree ON tree.parent_id=e.id AND tree.attribute_name='data'
                    JOIN oe_locatable n ON n.parent_id=tree.id AND n.archetype_node_id='at0002'
                    JOIN oe_element el ON el.id=n.id JOIN oe_data_value v ON v.id=el.value_id
                    WHERE e.composition_id=? AND e.entry_type='EVALUATION'
                    """, (row, number) -> row.getString(1), original.compositionId));
        }
    }

    @Test
    void removesAMistakenObservationByCorrectionAndDeletesAVisitWithATombstone() throws Exception {
        LOG.info("[Deletion] Remove a measurement in a new snapshot, then tombstone the visit without fallback");
        Visit first = CHRONIC.history.getFirst();
        Visit revised = new Visit(first.time, List.of(first.readings.getFirst()), first.diagnosis);
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            String ehr = patientId(connection, CHRONIC);
            Snapshot original = currentSnapshot(connection, ehr, first.time);
            Snapshot corrected = writeVisit(connection, ehr, revised, original);
            connection.commit();
            assertChart(connection, ehr, CHRONIC.today.time, List.of(revised, CHRONIC.history.get(1)));
            appendTombstone(connection, ehr, corrected);
            connection.commit();
            assertChart(connection, ehr, CHRONIC.today.time, List.of(CHRONIC.history.get(1)));
            assertEquals(List.of("523"), query(connection,
                    "SELECT lifecycle_state_code FROM oe_version_head WHERE versioned_object_id=?",
                    (row, number) -> row.getString(1), original.objectId));
            assertThrows(SQLException.class, () -> writeVisit(connection, ehr, first,
                    new Snapshot(null, original.objectId, original.objectId + "::visit-tests::4", 4)));
            connection.rollback();
        }
    }

    @Test
    void rejectsOneOfTwoConcurrentEditsInsteadOfLosingAnUpdate() throws Exception {
        LOG.info("[Concurrency] Two writers edit the same head; exactly one successor may commit");
        String ehr;
        Snapshot expectedHead;
        int compositionCount;
        try (Connection connection = open()) {
            ehr = patientId(connection, CHRONIC);
            expectedHead = currentSnapshot(connection, ehr, CHRONIC.history.getFirst().time);
            compositionCount = query(connection, "SELECT COUNT(*) FROM oe_composition",
                    (row, number) -> row.getInt(1)).getFirst();
        }
        Diagnosis first = new Diagnosis("edit-a", "Concurrent assessment A", "First concurrent clinician edit.");
        Diagnosis second = new Diagnosis("edit-b", "Concurrent assessment B", "Second concurrent clinician edit.");
        var barrier = new CyclicBarrier(2);
        var edits = List.of(first, second);
        var tasks = new ArrayList<Callable<Boolean>>();
        for (Diagnosis diagnosis : edits) {
            tasks.add(() -> {
                try (Connection connection = open()) {
                    connection.setAutoCommit(false);
                    barrier.await(10, TimeUnit.SECONDS);
                    try {
                        Visit prior = CHRONIC.history.getFirst();
                        writeVisit(connection, ehr, new Visit(prior.time, prior.readings, diagnosis), expectedHead);
                        connection.commit();
                        return true;
                    } catch (SQLException exception) {
                        connection.rollback();
                        if (!"40001".equals(exception.getSQLState()) && !exception.getMessage().contains("Stale edit")) {
                            throw exception;
                        }
                        return false;
                    }
                }
            });
        }
        try (var executor = Executors.newFixedThreadPool(2)) {
            var futures = executor.invokeAll(tasks, 25, TimeUnit.SECONDS);
            boolean firstWon = futures.getFirst().get(1, TimeUnit.SECONDS);
            boolean secondWon = futures.get(1).get(1, TimeUnit.SECONDS);
            assertTrue(firstWon != secondWon, "Exactly one stale-edit contender must commit");
            try (Connection connection = open()) {
                Visit prior = CHRONIC.history.getFirst();
                assertChart(connection, ehr, CHRONIC.today.time, List.of(
                        new Visit(prior.time, prior.readings, firstWon ? first : second), CHRONIC.history.get(1)));
                assertEquals(expectedHead.version + 1, currentSnapshot(connection, ehr, prior.time).version);
                assertEquals(List.of(compositionCount + 1), query(connection,
                        "SELECT COUNT(*) FROM oe_composition", (row, number) -> row.getInt(1)));
            }
        }
    }

    @Test
    void hidesAnIncompleteHeadAndRejectsCrossPatientVersionsAndBranchIdentifiers() throws Exception {
        LOG.info("[Incomplete version] Reject incompatible ownership/branches; never fall back to an old complete head");
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            String ehr = patientId(connection, CHRONIC);
            Visit first = CHRONIC.history.getFirst();
            Snapshot original = currentSnapshot(connection, ehr, first.time);
            String wrongOwnerDraft = draftComposition(connection, ehr, first.time.toString(), null);
            String otherEhr = patientId(connection, ROUTINE_CHECK);
            assertThrows(SQLException.class, () -> appendVersion(connection, otherEhr, wrongOwnerDraft,
                    original.objectId, original.version + 1, original.versionUid, first.time.toString(), "553"));
            connection.rollback();
            String draft = draftComposition(connection, ehr, first.time.toString(), null);
            appendVersion(connection, ehr, draft, original.objectId, original.version + 1,
                    original.versionUid, first.time.toString(), "553");
            connection.commit();
            assertChart(connection, ehr, CHRONIC.today.time, List.of(CHRONIC.history.get(1)));
            String incompleteUid = original.objectId + "::visit-tests::" + (original.version + 1);
            SQLException branch = assertThrows(SQLException.class, () -> execute(connection, """
                    INSERT INTO oe_version (id,versioned_object_id,version_uid,version_type,preceding_version_uid,
                    contribution_id,data_id,lifecycle_state_code,commit_audit,canonical_payload)
                    SELECT ?,versioned_object_id,?,'ORIGINAL_VERSION',version_uid,contribution_id,
                    data_id,'532','{}','{}' FROM oe_version WHERE version_uid=?
                    """, UUID.randomUUID().toString(), original.objectId + "::visit-tests::3.1.1", incompleteUid));
            assertTrue(branch.getMessage().contains("positive linear revision"));
            connection.rollback();
            writeVisit(connection, ehr, first, new Snapshot(draft, original.objectId,
                    incompleteUid, original.version + 1));
            connection.commit();
            assertChart(connection, ehr, CHRONIC.today.time, CHRONIC.history);
        }
    }

    @Test
    void normalizesOffsetTimesWithoutInventingTimeZonesOrLosingPrecision() throws Exception {
        LOG.info("[UTC] Sort mixed offsets chronologically; retain partial, unzoned and high-precision values");
        try (Connection connection = open()) {
            String ehr = patientId(connection, CHRONIC);
            String early = draftComposition(connection, ehr, "2026-01-01T10:00:00+02:00", null);
            String later = draftComposition(connection, ehr, "2026-01-01T08:30:00Z", null);
            assertEquals(List.of(early, later), query(connection, """
                    SELECT composition_id FROM oe_event_context WHERE composition_id IN (?,?)
                    AND start_time_utc<=? ORDER BY start_time_utc
                    """, (row, number) -> row.getString(1), early, later, LocalDateTime.parse("2026-01-01T09:00:00")));
            assertEquals(List.of("2026-01-01T10:00:00+02:00"), query(connection,
                    "SELECT start_time FROM oe_event_context WHERE composition_id=?",
                    (row, number) -> row.getString(1), early));
            for (var sample : Map.of("2026-01", "PARTIAL", "2026-01-01T09:00:00", "UNZONED",
                    "2026-01-01T09:00:00.123456789Z", "SUBMICROSECOND").entrySet()) {
                String draft = draftComposition(connection, ehr, sample.getKey(), null);
                assertEquals(List.of(sample.getValue()), query(connection, """
                        SELECT start_time_status FROM oe_event_context
                        WHERE composition_id=? AND start_time_utc IS NULL
                        """, (row, number) -> row.getString(1), draft));
            }
            assertThrows(SQLException.class, () -> execute(connection, """
                    UPDATE oe_event_context SET start_time='2026-02-30T09:00:00Z' WHERE composition_id=?
                    """, early));
            execute(connection, "UPDATE oe_event_context SET start_time='2026-01-01T09:00:00.123456-03:00'"
                    + " WHERE composition_id=?", early);
            assertEquals(List.of(LocalDateTime.parse("2026-01-01T12:00:00.123456")), query(connection,
                    "SELECT start_time_utc FROM oe_event_context WHERE composition_id=?",
                    (row, number) -> row.getObject(1, LocalDateTime.class), early));
            String value = UUID.randomUUID().toString();
            execute(connection, """
                    INSERT INTO oe_data_value (id,rm_type,canonical_payload,temporal_value)
                    VALUES (?,'DV_DATE_TIME','{"_type":"DV_DATE_TIME","value":"2026-01-01T10:00:00+02:00"}',?)
                    """, value, "2026-01-01T10:00:00+02:00");
            assertEquals(List.of(LocalDateTime.parse("2026-01-01T08:00:00")), query(connection,
                    "SELECT temporal_utc FROM oe_data_value WHERE id=? AND temporal_time_status='EXACT'",
                    (row, number) -> row.getObject(1, LocalDateTime.class), value));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"medication", "laboratory"})
    void followsAnOrderFromInstructionThroughActivityToAction(String kind) throws Exception {
        LOG.info("[{} order] Step 1: Clinician records an instruction and activity", kind);
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            String ehr = patientId(connection, CHRONIC);
            String otherEhr = patientId(connection, ROUTINE_CHECK);
            String composition = draftComposition(connection, ehr, "2026-07-10T09:00:00Z", null);
            String instruction = node(connection, ehr, composition, "INSTRUCTION", "at0000",
                    kind + " order", "content", 0, null);
            execute(connection, """
                    INSERT INTO oe_entry (id,composition_id,entry_type,language,encoding,subject,narrative)
                    VALUES (?,?,'INSTRUCTION','en','UTF-8',?,?)
                    """, instruction, composition, SUBJECT,
                    "{\"_type\":\"DV_TEXT\",\"value\":\"Synthetic " + kind + " order; not prescribing advice\"}");
            String activity = node(connection, ehr, instruction, "ACTIVITY", "at0001",
                    kind + " activity", "activities", 0, null);
            execute(connection, """
                    INSERT INTO oe_activity (id,instruction_id,timing,action_archetype_id)
                    VALUES (?,?,?,?)
                    """, activity, instruction, "{\"_type\":\"DV_PARSABLE\",\"value\":\"R1\",\"formalism\":\"ISO8601\"}",
                    "openEHR-EHR-ACTION.fixture_" + kind + ".v1");
            sealDraft(connection, ehr, composition, "2026-07-10T09:00:00Z");
            connection.commit();
            assertOrderState(connection, ehr, activity, "524");

            LOG.info("[{} order] Step 2: Start the activity in a separate, versioned action composition", kind);
            recordCareAction(connection, ehr, instruction, activity, "245", "2026-07-10T09:10:00Z");
            connection.commit();
            assertOrderState(connection, ehr, activity, "245");

            LOG.info("[{} order] Step 3: Roll back an action and verify another session cannot see it", kind);
            recordCareAction(connection, ehr, instruction, activity, "528", "2026-07-10T09:20:00Z");
            try (Connection reader = open()) {
                assertOrderState(reader, ehr, activity, "245");
            }
            connection.rollback();
            assertOrderState(connection, ehr, activity, "245");

            LOG.info("[{} order] Step 4: Reject an action linked to another patient's instruction", kind);
            assertThrows(SQLException.class, () -> recordCareAction(connection, otherEhr, instruction,
                    activity, "532", "2026-07-10T09:25:00Z"));
            connection.rollback();

            String finalState = kind.equals("medication") ? "532" : "528";
            LOG.info("[{} order] Step 5: Record the clinician-entered final state {}", kind, finalState);
            recordCareAction(connection, ehr, instruction, activity, finalState, "2026-07-10T11:30:00+02:00");
            connection.commit();
            assertOrderState(connection, ehr, activity, finalState);
            assertEquals(List.of(), query(connection,
                    "SELECT activity_id FROM oe_care_order_status WHERE ehr_id=?",
                    (row, number) -> row.getString(1), otherEhr));
            assertEquals(List.of(2), query(connection,
                    "SELECT COUNT(*) FROM oe_action_instruction WHERE activity_id=?",
                    (row, number) -> row.getInt(1), activity));
        }
    }

    private void assertOrderState(Connection connection, String ehr, String activity, String state) throws SQLException {
        assertEquals(List.of(state), query(connection,
                "SELECT state_code FROM oe_care_order_status WHERE ehr_id=? AND activity_id=?",
                (row, number) -> row.getString(1), ehr, activity));
    }

    private void recordCareAction(Connection connection, String ehr, String instruction, String activity,
                                  String state, String time) throws SQLException {
        String composition = draftComposition(connection, ehr, time, null);
        String action = node(connection, ehr, composition, "ACTION", "at0000", "Order action", "content", 0, null);
        execute(connection, """
                INSERT INTO oe_entry (id,composition_id,entry_type,language,encoding,subject,
                action_time,ism_transition,instruction_details)
                VALUES (?,?,'ACTION','en','UTF-8',?,?,?,?)
                """, action, composition, SUBJECT, time,
                "{\"current_state\":{\"defining_code\":{\"terminology_id\":{\"value\":\"openehr\"},"
                        + "\"code_string\":\"" + state + "\"}}}",
                "{\"instruction_id\":\"" + instruction + "\",\"activity_id\":\"" + activity + "\"}");
        execute(connection, """
                INSERT INTO oe_action_instruction (id,instruction_id,activity_id,ehr_id,state_code) VALUES (?,?,?,?,?)
                """, action, instruction, activity, ehr, state);
        sealDraft(connection, ehr, composition, time);
    }

    private void sealDraft(Connection connection, String ehr, String composition, String time) throws SQLException {
        String objectId = UUID.randomUUID().toString();
        execute(connection, """
                INSERT INTO oe_versioned_object (id,uid_value,ehr_id,object_type,owner_ref,time_created)
                VALUES (?,?,?,'COMPOSITION','{}',?)
                """, objectId, objectId, ehr, time);
        execute(connection, "UPDATE oe_locatable SET uid_value=? WHERE id=?",
                objectId + "::visit-tests::1", composition);
        appendVersion(connection, ehr, composition, objectId, 1, null, time, "532");
    }

    private Snapshot currentSnapshot(Connection connection, String ehrId, Instant time) throws SQLException {
        List<Snapshot> snapshots = query(connection, """
                SELECT c.id,c.versioned_object_id,c.version_uid,c.revision FROM oe_current_composition c
                JOIN oe_event_context x ON x.composition_id=c.id WHERE c.ehr_id=? AND x.start_time=?
                """, (row, number) -> new Snapshot(row.getString(1), row.getString(2),
                row.getString(3), row.getInt(4)), ehrId, time.toString());
        assertEquals(1, snapshots.size());
        return snapshots.getFirst();
    }

    private void appendTombstone(Connection connection, String ehr, Snapshot head) throws SQLException {
        String contribution = UUID.randomUUID().toString();
        execute(connection, "INSERT INTO oe_contribution (id,uid_value,ehr_id,audit) VALUES (?,?,?,'{}')",
                contribution, contribution, ehr);
        execute(connection, """
                INSERT INTO oe_version (id,versioned_object_id,version_uid,version_type,preceding_version_uid,
                contribution_id,lifecycle_state_code,commit_audit,canonical_payload)
                VALUES (?,?,?,'ORIGINAL_VERSION',?,?,'523','{}','{"_type":"ORIGINAL_VERSION"}')
                """, UUID.randomUUID().toString(), head.objectId,
                head.objectId + "::visit-tests::" + (head.version + 1), head.versionUid, contribution);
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
                """, (row, number) -> new Assessment(row.getObject(1, LocalDateTime.class).toInstant(ZoneOffset.UTC), row.getString(2),
                row.getString(3), row.getString(4), row.getString(5)),
                ehrId, LocalDateTime.ofInstant(cutoff, ZoneOffset.UTC), DIAGNOSIS_ARCHETYPE, TERMINOLOGY);
        assertEquals(expected.stream().map(visit -> new Assessment(visit.time, visit.diagnosis.code,
                visit.diagnosis.label, visit.diagnosis.note, diagnosisPayload(visit.diagnosis))).toList(),
                assessments, "Only this patient's selected diagnosis snapshots should appear");

        for (Metric metric : Metric.values()) {
            List<Measurement> measurements = query(connection, LEAF_COMPOSITIONS + """
                    SELECT ev.event_time_utc, dv.magnitude, dv.units, dv.canonical_payload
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
                    WHERE c.start_time <= ? AND ev.event_time_utc <= ? AND root.archetype_id = ?
                    ORDER BY ev.event_time_utc
                    """, (row, number) -> new Measurement(row.getObject(1, LocalDateTime.class).toInstant(ZoneOffset.UTC),
                    row.getBigDecimal(2).stripTrailingZeros(), row.getString(3), row.getString(4)),
                    ehrId, LocalDateTime.ofInstant(cutoff, ZoneOffset.UTC),
                    LocalDateTime.ofInstant(cutoff, ZoneOffset.UTC), metric.archetype());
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
        String composition = draftComposition(connection, ehrId, time, versionUid);
        for (int ordinal = 0; ordinal < visit.readings.size(); ordinal++) {
            writeObservation(connection, ehrId, composition, visit.readings.get(ordinal), time, ordinal);
        }
        writeDiagnosis(connection, ehrId, composition, visit.diagnosis, visit.readings.size());
        appendVersion(connection, ehrId, composition, objectId, version,
                preceding == null ? null : preceding.versionUid, time, "532");
        return new Snapshot(composition, objectId, versionUid, version);
    }

    private void appendVersion(Connection connection, String ehrId, String composition, String objectId,
                               int version, String precedingUid, String time, String state) throws SQLException {
        String versionUid = objectId + "::visit-tests::" + version;
        String contribution = UUID.randomUUID().toString();
        String audit = "{\"system_id\":\"visit-tests\",\"time_committed\":{\"value\":\"" + time + "\"}}";
        execute(connection, "INSERT INTO oe_contribution (id, uid_value, ehr_id, audit) VALUES (?, ?, ?, ?)",
                contribution, contribution, ehrId, audit);
        execute(connection, """
                INSERT INTO oe_version (id, versioned_object_id, version_uid, version_type,
                preceding_version_uid, contribution_id, data_id, lifecycle_state_code, commit_audit, canonical_payload)
                VALUES (?, ?, ?, 'ORIGINAL_VERSION', ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID().toString(), objectId, versionUid,
                precedingUid, contribution, composition, state, audit,
                "{\"_type\":\"ORIGINAL_VERSION\",\"uid\":{\"value\":\"" + versionUid + "\"}}");
    }

    private String draftComposition(Connection connection, String ehrId, String time, String versionUid)
            throws SQLException {
        String composition = node(connection, ehrId, null, "COMPOSITION", COMPOSITION_ARCHETYPE,
                "Patient visit", null, 0, COMPOSITION_ARCHETYPE);
        execute(connection, "UPDATE oe_locatable SET uid_value=?,template_key='visit-template' WHERE id=?",
                versionUid, composition);
        execute(connection, """
                INSERT INTO oe_composition (id,ehr_id,language,territory,category_code,category_value,composer)
                VALUES (?,?,'en','GB','433','event',?)
                """, composition, ehrId, CLINICIAN);
        execute(connection, """
                INSERT INTO oe_event_context (id,composition_id,start_time,location,setting_code,setting_value)
                VALUES (?,?,?,'Outpatient clinic','238','other care')
                """, UUID.randomUUID().toString(), composition, time);
        return composition;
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
