package net.talaatharb.openehr.migration;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import liquibase.database.Database;

public class LinearVersions extends JdbcMigration {

    private static final Set<String> STATES = Set.of("532", "553", "523");
    private static final Set<String> PARTIES = Set.of("PERSON", "ORGANISATION", "GROUP", "AGENT", "ROLE");

    @Override
    protected void apply(Connection connection, Database database) throws SQLException {
        var versions = new HashMap<String, Map<String, Object>>();
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT version_uid FROM oe_version")) {
            while (rows.next()) {
                var row = ClinicalGuards.required(connection, "SELECT * FROM oe_version WHERE version_uid=?", rows.getString(1));
                var owner = ClinicalGuards.required(connection, "SELECT * FROM oe_versioned_object WHERE id=?",
                        row.get("versioned_object_id"));
                row.put("revision", revision(row, owner));
                validateData(connection, row, owner);
                versions.put((String) row.get("version_uid"), row);
            }
        }
        var positions = new java.util.HashSet<String>();
        for (var row : versions.values()) {
            int revision = (Integer) row.get("revision");
            if (!positions.add(row.get("versioned_object_id") + ":" + revision)) {
                throw ClinicalGuards.violation("Multiple versions occupy the same linear revision");
            }
            if (revision == 1) {
                if (row.get("preceding_version_uid") != null) {
                    throw ClinicalGuards.violation("A first revision cannot have a predecessor");
                }
            } else {
                var preceding = versions.get(row.get("preceding_version_uid"));
                if (preceding == null || !Objects.equals(preceding.get("versioned_object_id"),
                        row.get("versioned_object_id")) || (Integer) preceding.get("revision") != revision - 1
                        || preceding.get("lifecycle_state_code").equals("523")) {
                    throw ClinicalGuards.violation("Incomplete, branched or deleted predecessor chain: "
                            + row.get("version_uid"));
                }
            }
        }
        try (var statement = connection.prepareStatement("UPDATE oe_version SET revision=? WHERE version_uid=?")) {
            for (var row : versions.values()) {
                statement.setObject(1, row.get("revision"));
                statement.setObject(2, row.get("version_uid"));
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    static void validateInsert(Connection connection, Map<String, Object> old, Map<String, Object> row)
            throws SQLException {
        if (old != null || row == null) {
            throw ClinicalGuards.violation("Versions are append-only");
        }
        var owner = ClinicalGuards.required(connection, "SELECT * FROM oe_versioned_object WHERE id=? FOR UPDATE",
                row.get("versioned_object_id"));
        int revision = revision(row, owner);
        if (row.get("revision") != null && ((Number) row.get("revision")).intValue() != revision) {
            throw ClinicalGuards.violation("revision must agree with the version UID");
        }
        var head = ClinicalGuards.one(connection,
                "SELECT version_uid, revision, lifecycle_state_code FROM oe_version "
                        + "WHERE versioned_object_id=? ORDER BY revision DESC LIMIT 1 FOR UPDATE",
                row.get("versioned_object_id"));
        if (head == null ? revision != 1 || row.get("preceding_version_uid") != null
                : !Objects.equals(head.get("version_uid"), row.get("preceding_version_uid"))
                || revision != ((Number) head.get("revision")).intValue() + 1
                || head.get("lifecycle_state_code").equals("523")) {
            throw new SQLException("Stale edit, branching or restoration of a deleted object is not allowed", "40001");
        }
        validateData(connection, row, owner);
        row.put("revision", revision);
    }

    private static int revision(Map<String, Object> row, Map<String, Object> owner) throws SQLException {
        String[] parts = ((String) row.get("version_uid")).split("::", -1);
        if (parts.length != 3 || !parts[0].equals(owner.get("uid_value")) || parts[1].isBlank()
                || !parts[2].matches("[1-9][0-9]{0,8}")) {
            throw ClinicalGuards.violation("Expected object UID::creating system::positive linear revision");
        }
        return Integer.parseInt(parts[2]);
    }

    private static void validateData(Connection connection, Map<String, Object> row, Map<String, Object> owner)
            throws SQLException {
        Object state = row.get("lifecycle_state_code");
        if (!STATES.contains(state) || (state.equals("523") != (row.get("data_id") == null))) {
            throw ClinicalGuards.violation("Deletion requires a data-free tombstone; other states require data");
        }
        var contribution = ClinicalGuards.required(connection, "SELECT ehr_id FROM oe_contribution WHERE id=? FOR UPDATE",
                row.get("contribution_id"));
        if (!Objects.equals(contribution.get("ehr_id"), owner.get("ehr_id"))) {
            throw ClinicalGuards.violation("Contribution and versioned object must belong to the same EHR");
        }
        if (row.get("data_id") != null) {
            var data = ClinicalGuards.required(connection, "SELECT * FROM oe_locatable WHERE id=? FOR UPDATE",
                    row.get("data_id"));
            boolean typeMatches = Objects.equals(owner.get("object_type"), data.get("rm_type"))
                    || owner.get("object_type").equals("PARTY") && PARTIES.contains(data.get("rm_type"));
            if (data.get("parent_id") != null || !Objects.equals(data.get("id"), data.get("root_id"))
                    || !Objects.equals(data.get("ehr_id"), owner.get("ehr_id")) || !typeMatches) {
                throw ClinicalGuards.violation("Version data must be a root of the correct RM type and EHR");
            }
        }
    }
}
