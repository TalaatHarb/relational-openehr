package net.talaatharb.openehr.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nedap.archie.aom.OperationalTemplate;
import com.nedap.archie.flattener.InMemoryFullArchetypeRepository;
import com.nedap.archie.json.JacksonUtil;
import com.nedap.archie.rm.RMObject;
import com.nedap.archie.rminfo.ArchieRMInfoLookup;
import com.nedap.archie.rmobjectvalidator.RMObjectValidator;
import com.nedap.archie.rmobjectvalidator.ValidationConfiguration;
import lombok.RequiredArgsConstructor;
import net.talaatharb.openehr.repository.TemplateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TemplateValidationService {

    private final TemplateRepository templates;
    private final ObjectMapper json = JacksonUtil.getObjectMapper().copy()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    public void validate(String templateKey, String canonicalPayload) {
        validatePayload(templateKey, canonicalPayload);
    }

    JsonNode validatePayload(String templateKey, String canonicalPayload) {
        VisitChecks.text(templateKey, "Template key", 36);
        VisitChecks.text(canonicalPayload, "RM payload", Integer.MAX_VALUE);
        var stored = templates.findById(templateKey)
                .orElseThrow(() -> new VisitValidationException("Unknown template"));
        if (!"OPT2_JSON".equals(stored.getFormat())) {
            throw new VisitValidationException("Full RM validation requires an OPT2_JSON template");
        }
        try {
            var template = json.readValue(stored.getDefinition(), OperationalTemplate.class);
            if (template == null || template.getDefinition() == null || template.getArchetypeId() == null
                    || !stored.getRootArchetypeId().equals(template.getArchetypeId().getFullId())) {
                throw new VisitValidationException("Registered OPT2 must define its declared root archetype");
            }
            JsonNode payload = json.readTree(canonicalPayload);
            if (!payload.isObject()
                    || !payload.path("_type").asText().equals(template.getDefinition().getRmTypeName())
                    || !stored.getRootArchetypeId().equals(payload.path("archetype_node_id").asText())) {
                throw new VisitValidationException("Expected payload root " + stored.getRootArchetypeId()
                        + " (" + template.getDefinition().getRmTypeName()
                        + "), received " + payload.path("archetype_node_id").asText() + " (" + payload.path("_type").asText() + ")");
            }
            var repository = new InMemoryFullArchetypeRepository();
            repository.addArchetype(template);
            var validator = new RMObjectValidator(ArchieRMInfoLookup.getInstance(), repository,
                    new ValidationConfiguration.Builder().build());
            var messages = validator.validate(template, json.readValue(canonicalPayload, RMObject.class));
            if (!messages.isEmpty()) {
                throw new VisitValidationException("RM payload violates its template: " + messages);
            }
            return payload;
        } catch (JsonProcessingException exception) {
            throw new VisitValidationException("Invalid OPT2 or canonical RM JSON", exception);
        }
    }
}
