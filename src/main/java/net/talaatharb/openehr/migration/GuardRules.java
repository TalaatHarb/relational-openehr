package net.talaatharb.openehr.migration;

import java.util.List;
import java.util.Set;

final class GuardRules {

    private GuardRules() {
    }

    static final List<Rule> OWNERSHIP = List.of(
            new Rule("oe_locatable", null, null, false, "{row}.root_id"),
            located("oe_ehr_status", "EHR_STATUS", null, false),
            located("oe_composition", "COMPOSITION", null, false),
            located("oe_section", "SECTION", "composition_id", true),
            located("oe_entry", null, "composition_id", true),
            located("oe_history", "HISTORY", "entry_id", false),
            located("oe_event", null, "history_id", false),
            located("oe_item_structure", null, null, false),
            located("oe_cluster", "CLUSTER", null, false),
            located("oe_element", "ELEMENT", null, false),
            located("oe_activity", "ACTIVITY", "instruction_id", false),
            located("oe_folder", "FOLDER", null, false),
            located("oe_party", null, null, false),
            located("oe_party_identity", "PARTY_IDENTITY", "party_id", false),
            located("oe_contact", "CONTACT", "party_id", false),
            located("oe_address", "ADDRESS", "contact_id", false),
            located("oe_party_relationship", "PARTY_RELATIONSHIP", "source_party_id", false),
            located("oe_capability", "CAPABILITY", "role_id", false),
            located("oe_extract", "EXTRACT", null, false),
            located("oe_extract_chapter", "EXTRACT_CHAPTER,EXTRACT_ENTITY_CHAPTER", "extract_id", false),
            indirect("oe_event_context", "composition_id"),
            indirect("oe_folder_item", "folder_id"),
            indirect("oe_link", "source_id"),
            indirect("oe_extract_content", "chapter_id"),
            new Rule("oe_data_value", null, null, false,
                    "(SELECT n.root_id FROM oe_element e JOIN oe_locatable n ON n.id=e.id WHERE e.value_id={row}.id)"),
            new Rule("oe_participation", null, null, false,
                    "COALESCE((SELECT root_id FROM oe_locatable WHERE id={row}.entry_id),"
                            + "(SELECT n.root_id FROM oe_event_context c JOIN oe_locatable n ON n.id=c.composition_id"
                            + " WHERE c.id={row}.context_id))"),
            new Rule("oe_versioned_object", null, null, false, null),
            new Rule("oe_contribution", null, null, false, null),
            new Rule("oe_attestation", null, null, false, null));

    static final Rule VERSION = new Rule("oe_version", null, null, false, "{row}.data_id");
    static final Rule CARE = located("oe_action_instruction", "ACTION", null, false);

    static Rule find(String table) {
        if (table.equals(VERSION.table)) {
            return VERSION;
        }
        if (table.equals(CARE.table)) {
            return CARE;
        }
        return OWNERSHIP.stream().filter(rule -> rule.table.equals(table)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No clinical guard for " + table));
    }

    private static Rule located(String table, String types, String owner, boolean rootOwner) {
        return new Rule(table, types, owner, rootOwner,
                "(SELECT root_id FROM oe_locatable WHERE id={row}.id)");
    }

    private static Rule indirect(String table, String column) {
        return new Rule(table, null, null, false,
                "(SELECT root_id FROM oe_locatable WHERE id={row}." + column + ")");
    }

    record Rule(String table, String types, String owner, boolean rootOwner, String rootSql) {
        boolean located() {
            return rootSql != null && rootSql.equals("(SELECT root_id FROM oe_locatable WHERE id={row}.id)");
        }

        Set<String> allowedTypes() {
            return types == null ? Set.of() : Set.of(types.split(","));
        }
    }
}
