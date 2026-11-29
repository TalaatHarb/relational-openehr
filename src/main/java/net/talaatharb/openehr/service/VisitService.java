package net.talaatharb.openehr.service;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nedap.archie.json.JacksonUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.talaatharb.openehr.entity.CompositionEntity;
import net.talaatharb.openehr.entity.ContributionEntity;
import net.talaatharb.openehr.entity.DataValueEntity;
import net.talaatharb.openehr.entity.ElementEntity;
import net.talaatharb.openehr.entity.EntryEntity;
import net.talaatharb.openehr.entity.EventContextEntity;
import net.talaatharb.openehr.entity.EventEntity;
import net.talaatharb.openehr.entity.HistoryEntity;
import net.talaatharb.openehr.entity.ItemStructureEntity;
import net.talaatharb.openehr.entity.LocatableEntity;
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
import net.talaatharb.openehr.repository.HistoryRepository;
import net.talaatharb.openehr.repository.ItemStructureRepository;
import net.talaatharb.openehr.repository.LocatableRepository;
import net.talaatharb.openehr.repository.TemplateRepository;
import net.talaatharb.openehr.repository.VersionRepository;
import net.talaatharb.openehr.repository.VersionedObjectRepository;
import net.talaatharb.openehr.service.VisitCommand.Assessment;
import net.talaatharb.openehr.service.VisitCommand.Measurement;
import net.talaatharb.openehr.service.VisitCommand.TemplatePayload;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class VisitService {

    private final EhrRepository ehrs;
    private final EhrStatusRepository statuses;
    private final ArchetypeRepository archetypes;
    private final TemplateRepository templates;
    private final VersionedObjectRepository objects;
    private final LocatableRepository nodes;
    private final CompositionRepository compositions;
    private final EventContextRepository contexts;
    private final EntryRepository entries;
    private final HistoryRepository histories;
    private final EventRepository events;
    private final ItemStructureRepository structures;
    private final ElementRepository elements;
    private final DataValueRepository values;
    private final ContributionRepository contributions;
    private final VersionRepository versions;
    private final TemplateValidationService payloadValidator;
    private final ObjectMapper json = JacksonUtil.getObjectMapper().copy()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    @Value("${openehr.service.system-id:relational-openehr}")
    private String systemId;

    public VisitVersion create(VisitCommand command) {
        validate(command);
        var object = new VersionedObjectEntity();
        object.setId(id());
        object.setUidValue(object.getId());
        object.setEhrId(command.ehrId());
        object.setObjectType("COMPOSITION");
        object.setOwnerRef(encode(Map.of("namespace", "local", "type", "EHR",
                "id", Map.of("value", ehrs.findById(command.ehrId()).orElseThrow().getUidValue()))));
        object.setTimeCreated(Instant.now().truncatedTo(ChronoUnit.MICROS).toString());
        objects.saveAndFlush(object);
        return write(command, object, null);
    }

    public VisitVersion correct(String objectId, String expectedVersionUid, VisitCommand command) {
        validate(command);
        Head head = head(command.ehrId(), objectId, expectedVersionUid);
        return write(command, head.object(), head.version());
    }

    public VisitVersion delete(String ehrId, String objectId, String expectedVersionUid, String committer) {
        writableStatus(ehrId);
        objectJson(committer, "Committer");
        validateSystemId();
        Head head = head(ehrId, objectId, expectedVersionUid);
        return seal(ehrId, head.object(), null, head.version(), "523", committer);
    }

    private Head head(String ehrId, String objectId, String expectedVersionUid) {
        VisitChecks.text(objectId, "Versioned object ID", 36);
        VisitChecks.text(expectedVersionUid, "Expected version UID", 255);
        var object = objects.findForUpdate(objectId, ehrId)
                .orElseThrow(() -> new VisitValidationException("No versioned object belongs to this EHR"));
        if (!"COMPOSITION".equals(object.getObjectType())) {
            throw new VisitValidationException("Only composition objects are supported");
        }
        // Locking reads also see the latest head under MySQL's REPEATABLE READ isolation.
        var head = versions.findTopByVersionedObjectIdOrderByRevisionDesc(objectId)
                .orElseThrow(() -> new VisitValidationException("Versioned object has no local head"));
        if (!head.getVersionUid().equals(expectedVersionUid) || "523".equals(head.getLifecycleStateCode())) {
            throw new StaleVersionException("Expected version is no longer a writable current head");
        }
        if (head.getRevision() >= 999_999_999) {
            throw new VisitValidationException("Maximum supported linear revision reached");
        }
        return new Head(object, head);
    }

    private void validate(VisitCommand command) {
        if (command == null) {
            throw new VisitValidationException("Visit command is required");
        }
        validateSystemId();
        writableStatus(command.ehrId());
        VisitChecks.utc(command.time());
        VisitChecks.text(command.language(), "Language", 32);
        VisitChecks.text(command.territory(), "Territory", 32);
        VisitChecks.text(command.location(), "Location", 255);
        objectJson(command.composer(), "Composer");
        VisitChecks.text(command.templateKey(), "Template key", 36);
        var template = templates.findById(command.templateKey())
                .orElseThrow(() -> new VisitValidationException("Unknown visit template"));
        archetype(template.getRootArchetypeId(), "COMPOSITION");
        if (command.measurements() == null || command.measurements().isEmpty() || command.assessment() == null) {
            throw new VisitValidationException("Visit requires measurements and an assessment");
        }
        for (Measurement reading : command.measurements()) {
            archetype(reading.archetypeId(), "OBSERVATION");
            VisitChecks.text(reading.nodeId(), "Measurement node", 255);
            VisitChecks.text(reading.label(), "Measurement label", 1024);
            VisitChecks.text(reading.units(), "Quantity units", 255);
            VisitChecks.utc(reading.time());
            if (reading.magnitude() == null) {
                throw new VisitValidationException("Quantity magnitude is required");
            }
            try {
                var exact = reading.magnitude().stripTrailingZeros();
                if (exact.scale() > 12 || (long) exact.precision() - exact.scale() > 26) {
                    throw new VisitValidationException("Quantity cannot be represented exactly as NUMERIC(38,12)");
                }
            } catch (ArithmeticException exception) {
                throw new VisitValidationException("Quantity cannot be represented exactly as NUMERIC(38,12)", exception);
            }
            if (reading.payload() != null) {
                JsonNode payload = validatedPayload(reading.payload(), reading.archetypeId());
                entryFields(payload, command);
                JsonNode events = payload.path("data").path("events");
                if (!events.isArray() || events.size() != 1
                        || !"POINT_EVENT".equals(events.get(0).path("_type").asText())
                        || !sameTime(events.get(0).path("time"), reading.time())
                        || !sameTime(payload.path("data").path("origin"), reading.time())) {
                    throw new VisitValidationException("Payload must project one point event and origin at the measurement's UTC time");
                }
                JsonNode value = valueAt(events.get(0).path("data"), reading.nodeId());
                if (!"DV_QUANTITY".equals(value.path("_type").asText())
                        || !value.path("magnitude").isNumber()
                        || value.path("magnitude").decimalValue().compareTo(reading.magnitude()) != 0
                        || !reading.units().equals(value.path("units").asText())) {
                    throw new VisitValidationException("Validated payload and quantity projection disagree");
                }
            }
        }
        Assessment assessment = command.assessment();
        archetype(assessment.archetypeId(), "EVALUATION");
        VisitChecks.text(assessment.diagnosisNodeId(), "Diagnosis node", 255);
        VisitChecks.text(assessment.noteNodeId(), "Assessment note node", 255);
        if (assessment.diagnosisNodeId().equals(assessment.noteNodeId())) {
            throw new VisitValidationException("Diagnosis and note require distinct nodes");
        }
        VisitChecks.text(assessment.terminologyId(), "Terminology", 255);
        VisitChecks.text(assessment.code(), "Diagnosis code", 255);
        VisitChecks.text(assessment.label(), "Diagnosis label", Integer.MAX_VALUE);
        VisitChecks.text(assessment.note(), "Assessment note", Integer.MAX_VALUE);
        if (assessment.payload() != null) {
            JsonNode payload = validatedPayload(assessment.payload(), assessment.archetypeId());
            entryFields(payload, command);
            JsonNode value = valueAt(payload.path("data"), assessment.diagnosisNodeId());
            JsonNode note = valueAt(payload.path("data"), assessment.noteNodeId());
            if (!"DV_CODED_TEXT".equals(value.path("_type").asText())
                    || !assessment.label().equals(value.path("value").asText())
                    || !assessment.code().equals(value.path("defining_code").path("code_string").asText())
                    || !assessment.terminologyId().equals(value.path("defining_code").path("terminology_id").path("value").asText())
                    || !"DV_TEXT".equals(note.path("_type").asText())
                    || !assessment.note().equals(note.path("value").asText())) {
                throw new VisitValidationException("Validated payload and assessment projections disagree");
            }
        }
    }

    private boolean sameTime(JsonNode time, Instant expected) {
        try {
            return OffsetDateTime.parse(time.path("value").asText()).toInstant().equals(expected);
        } catch (DateTimeParseException exception) {
            throw new VisitValidationException("Projected payload times require complete offset date-times", exception);
        }
    }

    private void entryFields(JsonNode payload, VisitCommand command) {
        if (!command.language().equals(payload.path("language").path("code_string").asText())
                || !"UTF-8".equals(payload.path("encoding").path("code_string").asText())
                || !objectJson(writableStatus(command.ehrId()), "EHR subject").equals(payload.path("subject"))
                || (payload.hasNonNull("provider")
                    && !objectJson(command.composer(), "Composer").equals(payload.path("provider")))) {
            throw new VisitValidationException("Payload language, encoding, subject and provider must match the visit");
        }
    }

    private JsonNode validatedPayload(TemplatePayload payload, String archetypeId) {
        JsonNode node = payloadValidator.validatePayload(payload.templateKey(), payload.canonicalPayload());
        if (!archetypeId.equals(node.path("archetype_node_id").asText())) {
            throw new VisitValidationException("Entry payload must match its projected archetype");
        }
        return node;
    }

    private JsonNode valueAt(JsonNode payload, String nodeId) {
        var matches = payload.findParents("archetype_node_id").stream()
                .filter(node -> nodeId.equals(node.path("archetype_node_id").asText())).toList();
        if (matches.size() != 1 || !"ELEMENT".equals(matches.getFirst().path("_type").asText())) {
            throw new VisitValidationException("Validated payload must contain one unambiguous element for the projected node");
        }
        return matches.getFirst().path("value");
    }

    private String writableStatus(String ehrId) {
        VisitChecks.text(ehrId, "EHR ID", 36);
        var status = statuses.findByEhrId(ehrId)
                .orElseThrow(() -> new VisitValidationException("Unknown EHR or missing EHR status"));
        if (!Boolean.TRUE.equals(status.getIsModifiable())) {
            throw new VisitValidationException("EHR is not modifiable");
        }
        objectJson(status.getSubject(), "EHR subject");
        return status.getSubject();
    }

    private void validateSystemId() {
        if (systemId == null || !systemId.matches("[A-Za-z0-9._-]{1,64}")) {
            throw new VisitValidationException("Service system ID must contain 1-64 letters, digits, dots, underscores or hyphens");
        }
    }

    private void archetype(String archetypeId, String type) {
        VisitChecks.text(archetypeId, "Archetype ID", 255);
        var archetype = archetypes.findById(archetypeId)
                .orElseThrow(() -> new VisitValidationException("Unknown archetype"));
        if (!type.equals(archetype.getRmType())) {
            throw new VisitValidationException("Archetype RM type must be " + type);
        }
    }

    private VisitVersion write(VisitCommand command, VersionedObjectEntity object, VersionEntity preceding) {
        log.info("Staging visit graph and clinical entries");
        String rootArchetype = templates.findById(command.templateKey()).orElseThrow().getRootArchetypeId();
        String uid = uid(object.getUidValue(), preceding == null ? 1 : preceding.getRevision() + 1);
        String root = node(command.ehrId(), null, "COMPOSITION", rootArchetype, "Patient visit",
                null, 0, rootArchetype, null);
        var rootNode = nodes.findById(root).orElseThrow();
        rootNode.setTemplateKey(command.templateKey());
        rootNode.setUidValue(uid);
        nodes.saveAndFlush(rootNode);
        var composition = new CompositionEntity();
        composition.setId(root);
        composition.setEhrId(command.ehrId());
        composition.setLanguage(command.language());
        composition.setTerritory(command.territory());
        composition.setCategoryCode("433");
        composition.setCategoryValue("event");
        composition.setComposer(command.composer());
        compositions.saveAndFlush(composition);
        var context = new EventContextEntity();
        context.setId(id());
        context.setCompositionId(root);
        context.setStartTime(command.time().toString());
        context.setLocation(command.location());
        context.setSettingCode("238");
        context.setSettingValue("other care");
        contexts.saveAndFlush(context);
        String subject = writableStatus(command.ehrId());
        for (int ordinal = 0; ordinal < command.measurements().size(); ordinal++) {
            observation(command, root, command.measurements().get(ordinal), ordinal, subject);
        }
        assessment(command, root, command.measurements().size(), subject);
        return seal(command.ehrId(), object, root, preceding, "532", command.composer());
    }

    private void observation(VisitCommand command, String root, Measurement reading, int ordinal, String subject) {
        String entry = node(command.ehrId(), root, "OBSERVATION", reading.archetypeId(), reading.label(),
                "content", ordinal, reading.archetypeId(), reading.payload());
        entry(entry, root, "OBSERVATION", command, subject);
        String historyId = node(command.ehrId(), entry, "HISTORY", "at0001", "History", "data", 0, null, null);
        var history = new HistoryEntity();
        history.setId(historyId);
        history.setEntryId(entry);
        history.setOrigin(reading.time().toString());
        histories.saveAndFlush(history);
        String eventId = node(command.ehrId(), historyId, "POINT_EVENT", "at0002", "Measurement", "events", 0, null, null);
        var event = new EventEntity();
        event.setId(eventId);
        event.setHistoryId(historyId);
        event.setEventType("POINT_EVENT");
        event.setTimeValue(reading.time().toString());
        events.saveAndFlush(event);
        String tree = tree(command.ehrId(), eventId);
        var value = new DataValueEntity();
        value.setId(id());
        value.setRmType("DV_QUANTITY");
        value.setMagnitude(reading.magnitude());
        value.setUnits(reading.units());
        value.setCanonicalPayload(encode(Map.of("_type", "DV_QUANTITY", "magnitude", reading.magnitude(), "units", reading.units())));
        element(command.ehrId(), tree, reading.nodeId(), reading.label(), 0, values.saveAndFlush(value).getId());
    }

    private void assessment(VisitCommand command, String root, int ordinal, String subject) {
        Assessment assessment = command.assessment();
        String entry = node(command.ehrId(), root, "EVALUATION", assessment.archetypeId(), "Diagnosis",
                "content", ordinal, assessment.archetypeId(), assessment.payload());
        entry(entry, root, "EVALUATION", command, subject);
        String tree = tree(command.ehrId(), entry);
        var diagnosis = new DataValueEntity();
        diagnosis.setId(id());
        diagnosis.setRmType("DV_CODED_TEXT");
        diagnosis.setTextValue(assessment.label());
        diagnosis.setTerminologyId(assessment.terminologyId());
        diagnosis.setCodeString(assessment.code());
        diagnosis.setCanonicalPayload(encode(Map.of("_type", "DV_CODED_TEXT", "value", assessment.label(),
                "defining_code", Map.of("terminology_id", Map.of("value", assessment.terminologyId()), "code_string", assessment.code()))));
        element(command.ehrId(), tree, assessment.diagnosisNodeId(), "Diagnosis", 0, values.saveAndFlush(diagnosis).getId());
        var note = new DataValueEntity();
        note.setId(id());
        note.setRmType("DV_TEXT");
        note.setTextValue(assessment.note());
        note.setCanonicalPayload(encode(Map.of("_type", "DV_TEXT", "value", assessment.note())));
        element(command.ehrId(), tree, assessment.noteNodeId(), "Assessment", 1, values.saveAndFlush(note).getId());
    }

    private VisitVersion seal(String ehr, VersionedObjectEntity object, String root, VersionEntity preceding, String state, String committer) {
        int revision = preceding == null ? 1 : preceding.getRevision() + 1;
        String versionUid = uid(object.getUidValue(), revision);
        String audit = encode(Map.of("system_id", systemId, "committer", objectJson(committer, "Committer"),
                "time_committed", Map.of("value", Instant.now().truncatedTo(ChronoUnit.MICROS).toString())));
        var contribution = new ContributionEntity();
        contribution.setId(id());
        contribution.setUidValue(contribution.getId());
        contribution.setEhrId(ehr);
        contribution.setAudit(audit);
        contributions.saveAndFlush(contribution);
        var version = new VersionEntity();
        version.setId(id());
        version.setVersionedObjectId(object.getId());
        version.setVersionUid(versionUid);
        version.setVersionType("ORIGINAL_VERSION");
        version.setPrecedingVersionUid(preceding == null ? null : preceding.getVersionUid());
        version.setContributionId(contribution.getId());
        version.setDataId(root);
        version.setLifecycleStateCode(state);
        version.setCommitAudit(audit);
        version.setCanonicalPayload(encode(Map.of("_type", "ORIGINAL_VERSION", "uid", Map.of("value", version.getVersionUid()))));
        VersionEntity stored = versions.saveAndFlush(version);
        log.info("Staged sealed snapshot at revision {} with lifecycle {}", stored.getRevision(), state);
        return new VisitVersion(root, object.getId(), stored.getVersionUid(), stored.getRevision());
    }

    private void entry(String id, String composition, String type, VisitCommand command, String subject) {
        var entry = new EntryEntity();
        entry.setId(id);
        entry.setCompositionId(composition);
        entry.setEntryType(type);
        entry.setLanguage(command.language());
        entry.setEncoding("UTF-8");
        entry.setSubject(subject);
        entry.setProvider(command.composer());
        entries.saveAndFlush(entry);
    }

    private String tree(String ehr, String parent) {
        String id = node(ehr, parent, "ITEM_TREE", "at0000", "Data", "data", 0, null, null);
        var tree = new ItemStructureEntity();
        tree.setId(id);
        tree.setStructureType("ITEM_TREE");
        structures.saveAndFlush(tree);
        return id;
    }

    private void element(String ehr, String parent, String code, String label, int ordinal, String value) {
        String id = node(ehr, parent, "ELEMENT", code, label, "items", ordinal, null, null);
        var element = new ElementEntity();
        element.setId(id);
        element.setValueId(value);
        elements.saveAndFlush(element);
    }

    private String node(String ehr, String parent, String type, String code, String name,
            String attribute, int ordinal, String archetype, TemplatePayload payload) {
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
        if (payload != null) {
            node.setTemplateKey(payload.templateKey());
            node.setRmPayload(payload.canonicalPayload());
        }
        return nodes.saveAndFlush(node).getId();
    }

    private JsonNode objectJson(String value, String field) {
        VisitChecks.text(value, field, Integer.MAX_VALUE);
        try {
            JsonNode node = json.readTree(value);
            if (!node.isObject()) {
                throw new VisitValidationException(field + " must be a JSON object");
            }
            return node;
        } catch (JsonProcessingException exception) {
            throw new VisitValidationException(field + " must be valid JSON", exception);
        }
    }

    private String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new VisitValidationException("Cannot serialize clinical JSON", exception);
        }
    }

    private String uid(String objectUid, int revision) {
        return VisitChecks.text(objectUid + "::" + systemId + "::" + revision, "Version UID", 255);
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }

    private record Head(VersionedObjectEntity object, VersionEntity version) { }
}
