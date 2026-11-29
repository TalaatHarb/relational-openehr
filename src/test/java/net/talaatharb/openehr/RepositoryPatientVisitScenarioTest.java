package net.talaatharb.openehr;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.talaatharb.openehr.PatientVisitScenarioTest.Diagnosis;
import net.talaatharb.openehr.PatientVisitScenarioTest.Metric;
import net.talaatharb.openehr.PatientVisitScenarioTest.Reading;
import net.talaatharb.openehr.PatientVisitScenarioTest.Scenario;
import net.talaatharb.openehr.PatientVisitScenarioTest.Visit;
import net.talaatharb.openehr.entity.ArchetypeEntity;
import net.talaatharb.openehr.entity.CompositionEntity;
import net.talaatharb.openehr.entity.ContributionEntity;
import net.talaatharb.openehr.entity.DataValueEntity;
import net.talaatharb.openehr.entity.EhrEntity;
import net.talaatharb.openehr.entity.EhrStatusEntity;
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
import net.talaatharb.openehr.entity.TemplateEntity;
import net.talaatharb.openehr.entity.VersionEntity;
import net.talaatharb.openehr.entity.VersionedObjectEntity;
import net.talaatharb.openehr.repository.ArchetypeRepository;
import net.talaatharb.openehr.repository.CompositionRepository;
import net.talaatharb.openehr.repository.ContributionRepository;
import net.talaatharb.openehr.repository.DataValueRepository;
import net.talaatharb.openehr.repository.EhrRepository;
import net.talaatharb.openehr.repository.EhrStatusRepository;
import net.talaatharb.openehr.repository.ElementRepository;
import net.talaatharb.openehr.repository.EntryRepository;
import net.talaatharb.openehr.repository.EventContextRepository;
import net.talaatharb.openehr.repository.EventRepository;
import net.talaatharb.openehr.repository.FolderItemRepository;
import net.talaatharb.openehr.repository.FolderRepository;
import net.talaatharb.openehr.repository.HistoryRepository;
import net.talaatharb.openehr.repository.ItemStructureRepository;
import net.talaatharb.openehr.repository.LocatableRepository;
import net.talaatharb.openehr.repository.TemplateRepository;
import net.talaatharb.openehr.repository.VersionRepository;
import net.talaatharb.openehr.repository.VersionedObjectRepository;
import net.talaatharb.openehr.repository.projection.AssessmentResult;
import net.talaatharb.openehr.repository.projection.MeasurementResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import static net.talaatharb.openehr.PatientVisitScenarioTest.CHRONIC;
import static net.talaatharb.openehr.PatientVisitScenarioTest.CLINICIAN;
import static net.talaatharb.openehr.PatientVisitScenarioTest.COMPOSITION_ARCHETYPE;
import static net.talaatharb.openehr.PatientVisitScenarioTest.DIAGNOSIS_ARCHETYPE;
import static net.talaatharb.openehr.PatientVisitScenarioTest.PREGNANCY;
import static net.talaatharb.openehr.PatientVisitScenarioTest.ROUTINE_CHECK;
import static net.talaatharb.openehr.PatientVisitScenarioTest.SCENARIOS;
import static net.talaatharb.openehr.PatientVisitScenarioTest.SUBJECT;
import static net.talaatharb.openehr.PatientVisitScenarioTest.TERMINOLOGY;
import static net.talaatharb.openehr.PatientVisitScenarioTest.diagnosisPayload;
import static net.talaatharb.openehr.PatientVisitScenarioTest.quantityPayload;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RepositoryPatientVisitScenarioTest {

    private static final Logger LOG = LoggerFactory.getLogger(RepositoryPatientVisitScenarioTest.class);

    @TempDir
    Path directory;

    private ConfigurableApplicationContext application;
    private TransactionTemplate writer;
    private TransactionTemplate reader;

    @BeforeEach
    void migrateAndSeedThroughRepositories() {
        startApplication();
        LOG.info("[Repository setup] Seeding the same three patient charts as the JDBC visit suite");
        writer.executeWithoutResult(status -> {
            registerArchetype(COMPOSITION_ARCHETYPE, "COMPOSITION", "Synthetic visit");
            registerArchetype(DIAGNOSIS_ARCHETYPE, "EVALUATION", "Synthetic diagnosis");
            for (Metric metric : Metric.values()) {
                registerArchetype(metric.archetype(), "OBSERVATION", metric.label);
            }
            var template = new TemplateEntity();
            template.setTemplateKey("visit-template");
            template.setTemplateId("test-patient-visit");
            template.setTemplateVersion("1");
            template.setRootArchetypeId(COMPOSITION_ARCHETYPE);
            template.setFormat("TEST_FIXTURE");
            template.setDefinition("Synthetic fixture");
            repository(TemplateRepository.class).saveAndFlush(template);
            for (Scenario scenario : SCENARIOS) {
                String ehr = createPatient(scenario);
                Visit first = scenario.history().getFirst();
                var previous = new ArrayList<>(first.readings());
                Reading reading = previous.getFirst();
                previous.set(0, new Reading(reading.metric(), reading.magnitude().add(BigDecimal.ONE)));
                Snapshot superseded = writeVisit(ehr, new Visit(first.time(), previous, first.diagnosis()), null);
                writeVisit(ehr, first, superseded);
                writeVisit(ehr, scenario.history().get(1), null);
            }
        });
        LOG.info("[Repository setup] Committed all patient charts and corrected historical snapshots");
    }

    private void startApplication() {
        application = SpringApplication.run(MigrationApplication.class,
                "--spring.datasource.url=jdbc:h2:file:" + directory.resolve("repository-visits") + ";DB_CLOSE_ON_EXIT=FALSE",
                "--spring.datasource.username=sa", "--spring.datasource.password=",
                "--spring.datasource.hikari.maximum-pool-size=2", "--spring.datasource.hikari.connection-timeout=5000",
                "--spring.liquibase.enabled=true",
                "--spring.liquibase.change-log=classpath:db/changelog/db.changelog-master.xml",
                "--spring.jpa.hibernate.ddl-auto=none",
                "--spring.jpa.properties.hibernate.jdbc.time_zone=Pacific/Honolulu",
                "--spring.main.web-application-type=none", "--logging.level.root=WARN",
                "--logging.level." + getClass().getName() + "=INFO");
        var manager = application.getBean(PlatformTransactionManager.class);
        writer = new TransactionTemplate(manager);
        reader = new TransactionTemplate(manager);
        reader.setReadOnly(true);
        reader.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @AfterEach
    void closeApplication() {
        if (application != null) {
            application.close();
        }
    }

    @Test
    void chronicPatientHistorySupportsNewMeasurementsAndDiagnosisThroughRepositories() {
        conductVisit(CHRONIC);
    }

    @Test
    void routineCheckupReviewsPastIllnessAndRecordsCurrentAssessmentThroughRepositories() {
        conductVisit(ROUTINE_CHECK);
    }

    @Test
    void pregnancyFollowUpReviewsMaternalAndFetalTrendsThroughRepositories() {
        conductVisit(PREGNANCY);
    }

    @Test
    void currentCompositionQueryDoesNotFallBackAfterIncompleteOrDeletedHeads() {
        LOG.info("[Repository lifecycle] Incomplete and deleted heads must suppress older complete snapshots");
        String ehr = patientId(CHRONIC);
        Snapshot head = reader.execute(status -> {
            List<CompositionEntity> selected = repository(CompositionRepository.class)
                    .findCurrentByEhrIdAndStartedOnOrBefore(ehr, utc(CHRONIC.history().getFirst().time()));
            assertEquals(1, selected.size());
            VersionEntity version = repository(VersionRepository.class).findByDataId(selected.getFirst().getId()).orElseThrow();
            return new Snapshot(version.getDataId(), version.getVersionedObjectId(), version.getVersionUid(), version.getRevision());
        });
        assertNotNull(head);
        Snapshot incomplete = writer.execute(status -> writeVisit(ehr, CHRONIC.history().getFirst(), head, "553"));
        assertNotNull(incomplete);
        reader.executeWithoutResult(status -> assertChart(ehr, CHRONIC.today().time(), List.of(CHRONIC.history().get(1))));
        writer.executeWithoutResult(status -> appendVersion(ehr, null, incomplete.objectId(), incomplete.version() + 1,
                incomplete.versionUid(), CHRONIC.today().time().toString(), "523"));
        reader.executeWithoutResult(status -> {
            assertChart(ehr, CHRONIC.today().time(), List.of(CHRONIC.history().get(1)));
            VersionEntity deleted = repository(VersionRepository.class)
                    .findFirstByVersionedObjectIdOrderByRevisionDesc(head.objectId()).orElseThrow();
            assertEquals("523", deleted.getLifecycleStateCode());
            assertTrue(repository(VersionRepository.class).findByDataId(head.compositionId()).isPresent());
        });
    }

    @Test
    void folderItemRepositoryUsesTheCompositeKey() {
        LOG.info("[Repository folder] Persist items sharing a folder and reload by folder/ordinal keys");
        String folderId = writer.execute(status -> {
            String node = node(null, null, "FOLDER", "at0000", "Folder", null, 0, null);
            var folder = new FolderEntity();
            folder.setId(node);
            repository(FolderRepository.class).saveAndFlush(folder);
            for (int ordinal = 0; ordinal < 2; ordinal++) {
                var item = new FolderItemEntity();
                item.setFolderId(node);
                item.setOrdinal(ordinal);
                item.setItemRef("{\"namespace\":\"fixture\",\"id\":{\"value\":\"document-" + ordinal + "\"}}");
                repository(FolderItemRepository.class).saveAndFlush(item);
            }
            return node;
        });
        assertNotNull(folderId);
        reader.executeWithoutResult(status -> {
            for (int ordinal = 0; ordinal < 2; ordinal++) {
                var item = repository(FolderItemRepository.class)
                        .findById(new FolderItemId(folderId, ordinal)).orElseThrow();
                assertEquals("{\"namespace\":\"fixture\",\"id\":{\"value\":\"document-" + ordinal + "\"}}", item.getItemRef());
            }
        });
    }

    private void conductVisit(Scenario scenario) {
        LOG.info("[Repository {}] Step 1: Look up the patient by public EHR UID", scenario.name());
        String ehr = patientId(scenario);
        reader.executeWithoutResult(status -> {
            Instant firstTime = scenario.history().getFirst().time();
            assertChart(ehr, firstTime.minusSeconds(1), List.of());
            LOG.info("[Repository {}] Step 2: Review history through {}; exclude later and superseded snapshots",
                    scenario.name(), firstTime);
            assertChart(ehr, firstTime, List.of(scenario.history().getFirst()));
            LOG.info("[Repository {}] Step 3: Review all prior diagnoses and measurement trends", scenario.name());
            assertChart(ehr, scenario.today().time(), scenario.history());
        });
        var updated = new ArrayList<>(scenario.history());
        updated.add(scenario.today());
        Snapshot saved = writer.execute(status -> {
            LOG.info("[Repository {}] Step 4: Save today's composition, observations and diagnosis", scenario.name());
            Snapshot snapshot = writeVisit(ehr, scenario.today(), null);
            for (Reading reading : scenario.today().readings()) {
                LOG.info("[Repository {}] Observation: {} = {} {}", scenario.name(),
                        reading.metric().label, reading.magnitude(), reading.metric().units);
            }
            LOG.info("[Repository {}] Clinician assessment: {}", scenario.name(), scenario.today().diagnosis().label());
            LOG.info("[Repository {}] Step 5: Read the staged chart through repository queries", scenario.name());
            assertChart(ehr, scenario.today().time(), updated);
            LOG.info("[Repository {}] Step 6: An independent transaction still sees only committed history", scenario.name());
            reader.executeWithoutResult(ignored -> assertChart(ehr, scenario.today().time(), scenario.history()));
            LOG.info("[Repository {}] Step 7: Commit the complete visit", scenario.name());
            return snapshot;
        });
        assertNotNull(saved);
        LOG.info("[Repository {}] Step 8: Restart the application and reopen the same H2 file", scenario.name());
        application.close();
        startApplication();
        reader.executeWithoutResult(status -> {
            assertChart(ehr, scenario.today().time(), updated);
            LOG.info("[Repository {}] Step 9: Verify observation/evaluation entry counts", scenario.name());
            var entries = repository(EntryRepository.class);
            assertEquals(scenario.today().readings().size(),
                    entries.countByCompositionIdAndEntryType(saved.compositionId(), "OBSERVATION"));
            assertEquals(1, entries.countByCompositionIdAndEntryType(saved.compositionId(), "EVALUATION"));
            LOG.info("[Repository {}] Step 10: Confirm the other patient charts are unchanged", scenario.name());
            var targetIds = repository(CompositionRepository.class)
                    .findCurrentByEhrIdAndStartedOnOrBefore(ehr, utc(scenario.today().time())).stream()
                    .map(CompositionEntity::getId).toList();
            for (Scenario other : SCENARIOS) {
                if (!other.equals(scenario)) {
                    String otherEhr = patientId(other);
                    Instant cutoff = scenario.today().time().isAfter(other.today().time())
                            ? scenario.today().time() : other.today().time();
                    assertChart(otherEhr, cutoff, other.history());
                    assertTrue(repository(EntryRepository.class).findAssessmentsInCompositions(otherEhr, targetIds,
                            DIAGNOSIS_ARCHETYPE, TERMINOLOGY, "at0002", "at0003").isEmpty());
                    assertTrue(repository(DataValueRepository.class).findMeasurementsInCompositions(otherEhr, targetIds,
                            Metric.SYSTOLIC.archetype(), "at0001", utc(cutoff)).isEmpty());
                }
            }
        });
        LOG.info("[Repository {}] Scenario completed successfully", scenario.name());
    }

    private void assertChart(String ehr, Instant cutoff, List<Visit> expected) {
        List<CompositionEntity> compositions = repository(CompositionRepository.class)
                .findCurrentByEhrIdAndStartedOnOrBefore(ehr, utc(cutoff));
        assertEquals(expected.size(), compositions.size(), "Current visit count");
        List<String> ids = compositions.stream().map(CompositionEntity::getId).toList();
        List<AssessmentResult> assessments = repository(EntryRepository.class)
                .findAssessmentsInCompositions(ehr, ids, DIAGNOSIS_ARCHETYPE, TERMINOLOGY, "at0002", "at0003");
        assertEquals(expected.stream().map(visit -> new AssessmentResult(utc(visit.time()), visit.diagnosis().code(),
                visit.diagnosis().label(), visit.diagnosis().note(), diagnosisPayload(visit.diagnosis()))).toList(),
                assessments, "Only this patient's selected diagnosis snapshots should appear");
        for (Metric metric : Metric.values()) {
            List<MeasurementResult> actual = repository(DataValueRepository.class)
                    .findMeasurementsInCompositions(ehr, ids, metric.archetype(), "at0001", utc(cutoff)).stream()
                    .map(row -> new MeasurementResult(row.time(), row.magnitude().stripTrailingZeros(),
                            row.units(), row.canonicalPayload())).toList();
            var measurements = expected.stream().flatMap(visit -> visit.readings().stream()
                    .filter(reading -> reading.metric() == metric)
                    .map(reading -> new MeasurementResult(utc(visit.time()), reading.magnitude().stripTrailingZeros(),
                            metric.units, quantityPayload(reading)))).toList();
            assertEquals(measurements, actual, "Patient-scoped repository trend for " + metric);
        }
    }

    private String createPatient(Scenario scenario) {
        var ehr = new EhrEntity();
        ehr.setEhrId(id());
        ehr.setUidValue(scenario.ehrUid());
        ehr.setSystemId("visit-tests");
        ehr.setTimeCreated(scenario.history().getFirst().time().toString());
        EhrEntity stored = repository(EhrRepository.class).saveAndFlush(ehr);
        String statusId = node(stored.getEhrId(), null, "EHR_STATUS", "at0000", "EHR status", null, 0, null);
        var status = new EhrStatusEntity();
        status.setId(statusId);
        status.setEhrId(stored.getEhrId());
        status.setSubject(SUBJECT);
        status.setIsQueryable(true);
        status.setIsModifiable(true);
        repository(EhrStatusRepository.class).saveAndFlush(status);
        return stored.getEhrId();
    }

    private String patientId(Scenario scenario) {
        return repository(EhrRepository.class).findByUidValue(scenario.ehrUid()).orElseThrow().getEhrId();
    }

    private Snapshot writeVisit(String ehr, Visit visit, Snapshot preceding) {
        return writeVisit(ehr, visit, preceding, "532");
    }

    private Snapshot writeVisit(String ehr, Visit visit, Snapshot preceding, String state) {
        String time = visit.time().toString();
        String objectId = preceding == null ? id() : preceding.objectId();
        int revision = preceding == null ? 1 : preceding.version() + 1;
        String versionUid = objectId + "::visit-tests::" + revision;
        if (preceding == null) {
            var object = new VersionedObjectEntity();
            object.setId(objectId);
            object.setUidValue(objectId);
            object.setEhrId(ehr);
            object.setObjectType("COMPOSITION");
            object.setOwnerRef("{\"id\":{\"value\":\"" + repository(EhrRepository.class).findById(ehr).orElseThrow().getUidValue()
                    + "\"},\"namespace\":\"local\",\"type\":\"EHR\"}");
            object.setTimeCreated(time);
            repository(VersionedObjectRepository.class).saveAndFlush(object);
        }
        String rootId = node(ehr, null, "COMPOSITION", COMPOSITION_ARCHETYPE, "Patient visit", null, 0, COMPOSITION_ARCHETYPE);
        var root = repository(LocatableRepository.class).findById(rootId).orElseThrow();
        root.setUidValue(versionUid);
        root.setTemplateKey("visit-template");
        repository(LocatableRepository.class).saveAndFlush(root);
        var composition = new CompositionEntity();
        composition.setId(rootId);
        composition.setEhrId(ehr);
        composition.setLanguage("en");
        composition.setTerritory("GB");
        composition.setCategoryCode("433");
        composition.setCategoryValue("event");
        composition.setComposer(CLINICIAN);
        repository(CompositionRepository.class).saveAndFlush(composition);
        var context = new EventContextEntity();
        context.setId(id());
        context.setCompositionId(rootId);
        context.setStartTime(time);
        context.setLocation("Outpatient clinic");
        context.setSettingCode("238");
        context.setSettingValue("other care");
        repository(EventContextRepository.class).saveAndFlush(context);
        for (int ordinal = 0; ordinal < visit.readings().size(); ordinal++) {
            writeObservation(ehr, rootId, visit.readings().get(ordinal), time, ordinal);
        }
        writeDiagnosis(ehr, rootId, visit.diagnosis(), visit.readings().size());
        VersionEntity version = appendVersion(ehr, rootId, objectId, revision,
                preceding == null ? null : preceding.versionUid(), time, state);
        assertEquals(revision, version.getRevision(), "Return the database-generated revision from saveAndFlush");
        return new Snapshot(rootId, objectId, versionUid, version.getRevision());
    }

    private VersionEntity appendVersion(String ehr, String root, String objectId, int revision,
                                        String precedingUid, String time, String state) {
        String audit = "{\"system_id\":\"visit-tests\",\"time_committed\":{\"value\":\"" + time + "\"}}";
        var contribution = new ContributionEntity();
        contribution.setId(id());
        contribution.setUidValue(contribution.getId());
        contribution.setEhrId(ehr);
        contribution.setAudit(audit);
        ContributionEntity stored = repository(ContributionRepository.class).saveAndFlush(contribution);
        var version = new VersionEntity();
        version.setId(id());
        version.setVersionedObjectId(objectId);
        version.setVersionUid(objectId + "::visit-tests::" + revision);
        version.setVersionType("ORIGINAL_VERSION");
        version.setPrecedingVersionUid(precedingUid);
        version.setContributionId(stored.getId());
        version.setDataId(root);
        version.setLifecycleStateCode(state);
        version.setCommitAudit(audit);
        version.setCanonicalPayload("{\"_type\":\"ORIGINAL_VERSION\",\"uid\":{\"value\":\"" + version.getVersionUid() + "\"}}");
        return repository(VersionRepository.class).saveAndFlush(version);
    }

    private void writeObservation(String ehr, String composition, Reading reading, String time, int ordinal) {
        String observation = node(ehr, composition, "OBSERVATION", reading.metric().archetype(),
                reading.metric().label, "content", ordinal, reading.metric().archetype());
        entry(observation, composition, "OBSERVATION");
        String historyId = node(ehr, observation, "HISTORY", "at0001", "History", "data", 0, null);
        var history = new HistoryEntity();
        history.setId(historyId);
        history.setEntryId(observation);
        history.setOrigin(time);
        repository(HistoryRepository.class).saveAndFlush(history);
        String eventId = node(ehr, historyId, "POINT_EVENT", "at0002", "Measurement", "events", 0, null);
        var event = new EventEntity();
        event.setId(eventId);
        event.setHistoryId(historyId);
        event.setEventType("POINT_EVENT");
        event.setTimeValue(time);
        repository(EventRepository.class).saveAndFlush(event);
        String tree = tree(ehr, eventId);
        var value = new DataValueEntity();
        value.setId(id());
        value.setRmType("DV_QUANTITY");
        value.setCanonicalPayload(quantityPayload(reading));
        value.setMagnitude(reading.magnitude());
        value.setUnits(reading.metric().units);
        DataValueEntity stored = repository(DataValueRepository.class).saveAndFlush(value);
        element(ehr, tree, "at0001", reading.metric().label, 0, stored.getId());
    }

    private void writeDiagnosis(String ehr, String composition, Diagnosis diagnosis, int ordinal) {
        String evaluation = node(ehr, composition, "EVALUATION", DIAGNOSIS_ARCHETYPE, "Diagnosis",
                "content", ordinal, DIAGNOSIS_ARCHETYPE);
        entry(evaluation, composition, "EVALUATION");
        String tree = tree(ehr, evaluation);
        var value = new DataValueEntity();
        value.setId(id());
        value.setRmType("DV_CODED_TEXT");
        value.setCanonicalPayload(diagnosisPayload(diagnosis));
        value.setTextValue(diagnosis.label());
        value.setTerminologyId(TERMINOLOGY);
        value.setCodeString(diagnosis.code());
        DataValueEntity stored = repository(DataValueRepository.class).saveAndFlush(value);
        element(ehr, tree, "at0002", "Diagnosis", 0, stored.getId());
        var note = new DataValueEntity();
        note.setId(id());
        note.setRmType("DV_TEXT");
        note.setCanonicalPayload("{\"_type\":\"DV_TEXT\",\"value\":\"" + diagnosis.note() + "\"}");
        note.setTextValue(diagnosis.note());
        DataValueEntity storedNote = repository(DataValueRepository.class).saveAndFlush(note);
        element(ehr, tree, "at0003", "Assessment", 1, storedNote.getId());
    }

    private void entry(String id, String composition, String type) {
        var entry = new EntryEntity();
        entry.setId(id);
        entry.setCompositionId(composition);
        entry.setEntryType(type);
        entry.setLanguage("en");
        entry.setEncoding("UTF-8");
        entry.setSubject(SUBJECT);
        entry.setProvider(CLINICIAN);
        repository(EntryRepository.class).saveAndFlush(entry);
    }

    private String tree(String ehr, String parent) {
        String id = node(ehr, parent, "ITEM_TREE", "at0000", "Data", "data", 0, null);
        var tree = new ItemStructureEntity();
        tree.setId(id);
        tree.setStructureType("ITEM_TREE");
        repository(ItemStructureRepository.class).saveAndFlush(tree);
        return id;
    }

    private void element(String ehr, String parent, String code, String label, int ordinal, String value) {
        String id = node(ehr, parent, "ELEMENT", code, label, "items", ordinal, null);
        var element = new ElementEntity();
        element.setId(id);
        element.setValueId(value);
        repository(ElementRepository.class).saveAndFlush(element);
    }

    private String node(String ehr, String parent, String type, String code, String name,
                        String attribute, int ordinal, String archetype) {
        var node = new LocatableEntity();
        node.setId(id());
        node.setEhrId(ehr);
        node.setParentId(parent);
        node.setRmType(type);
        node.setArchetypeNodeId(code);
        node.setNameValue(name);
        node.setAttributeName(attribute);
        node.setOrdinal(ordinal);
        node.setArchetypeId(archetype);
        return repository(LocatableRepository.class).saveAndFlush(node).getId();
    }

    private void registerArchetype(String id, String type, String concept) {
        var archetype = new ArchetypeEntity();
        archetype.setArchetypeId(id);
        archetype.setRmType(type);
        archetype.setRmVersion("1.1.0");
        archetype.setAdlVersion("1.4");
        archetype.setOriginalLanguage("en");
        archetype.setConcept(concept);
        archetype.setDefinition("Synthetic fixture, not a CKM archetype");
        repository(ArchetypeRepository.class).saveAndFlush(archetype);
    }

    private <R> R repository(Class<R> type) {
        return application.getBean(type);
    }

    private static LocalDateTime utc(Instant time) {
        return LocalDateTime.ofInstant(time, ZoneOffset.UTC);
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }

    private record Snapshot(String compositionId, String objectId, String versionUid, int version) { }
}
