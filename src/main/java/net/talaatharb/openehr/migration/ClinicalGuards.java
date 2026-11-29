package net.talaatharb.openehr.migration;

import java.io.IOException;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

final class ClinicalGuards {

    private ClinicalGuards() {
    }

    private static final Pattern ROOT_PARAMETER = Pattern.compile("\\{row}\\.([a-z_]+)");

    static void validate(Connection connection, GuardRules.Rule rule, Map<String, Object> old,
                         Map<String, Object> row, boolean enforceFrozen) throws SQLException {
        if (rule.table().equals("oe_version")) {
            LinearVersions.validateInsert(connection, old, row);
            return;
        }
        if (rule.table().equals("oe_attestation") && old != null) {
            throw violation("Attestations are append-only");
        }
        if (row != null) {
            if (rule.table().equals("oe_element") && row.get("value_id") != null) {
                one(connection, "SELECT id FROM oe_data_value WHERE id=? FOR UPDATE", row.get("value_id"));
            }
            if (rule.table().equals(GuardRules.CARE.table()) && scalar(connection,
                    "SELECT action_time_utc FROM oe_entry WHERE id=?", row.get("id")) == null) {
                throw violation("Linked care actions require a fully projected offset date-time");
            }
            if (rule.table().equals("oe_locatable")) {
                locate(connection, old, row);
            } else if (rule.located()) {
                var location = required(connection,
                        "SELECT rm_type, parent_id, root_id FROM oe_locatable WHERE id=?", row.get("id"));
                if (!rule.allowedTypes().isEmpty() && !rule.allowedTypes().contains(location.get("rm_type"))) {
                    throw violation(rule.table() + " has the wrong LOCATABLE RM type");
                }
                if (rule.owner() != null && !Objects.equals(row.get(rule.owner()),
                        location.get(rule.rootOwner() ? "root_id" : "parent_id"))) {
                    throw violation(rule.table() + " owner does not match containment");
                }
                if ((rule.table().equals("oe_composition") || rule.table().equals("oe_ehr_status"))
                        && location.get("parent_id") != null) {
                    throw violation(rule.table() + " must be a containment root");
                }
            }
        }
        if (enforceFrozen && (old == null || row == null || !sameCanonicalRow(old, row))
                && (frozen(connection, rule, old) || frozen(connection, rule, row))) {
            throw violation("Committed snapshot is immutable: " + rule.table());
        }
    }

    private static void locate(Connection connection, Map<String, Object> old, Map<String, Object> row)
            throws SQLException {
        if (old != null && (!Objects.equals(old.get("rm_type"), row.get("rm_type"))
                || !Objects.equals(old.get("ehr_id"), row.get("ehr_id")))) {
            throw violation("LOCATABLE RM type and EHR ownership cannot change");
        }
        String root = (String) row.get("id");
        if (row.get("parent_id") != null) {
            var parent = required(connection, "SELECT root_id, ehr_id FROM oe_locatable WHERE id=?", row.get("parent_id"));
            if (!Objects.equals(row.get("ehr_id"), parent.get("ehr_id"))) {
                throw violation("Child and parent must have identical EHR ownership, including null");
            }
            root = (String) parent.get("root_id");
        }
        if (old != null && !Objects.equals(old.get("parent_id"), row.get("parent_id"))) {
            if (one(connection, "SELECT id FROM oe_locatable WHERE parent_id=?", old.get("id")) != null) {
                throw violation("Cannot reparent a non-leaf subtree; create a new subtree");
            }
        } else if (old != null && !Objects.equals(row.get("root_id"), root)) {
            throw violation("root_id is database-maintained");
        }
        row.put("root_id", root);
    }

    private static boolean frozen(Connection connection, GuardRules.Rule rule, Map<String, Object> row)
            throws SQLException {
        if (row == null) {
            return false;
        }
        if (rule.table().equals("oe_versioned_object")) {
            return one(connection, "SELECT id FROM oe_version WHERE versioned_object_id=?", row.get("id")) != null;
        }
        if (rule.table().equals("oe_contribution")) {
            return one(connection, "SELECT id FROM oe_version WHERE contribution_id=?", row.get("id")) != null;
        }
        if (rule.rootSql() == null) {
            return false;
        }
        Object root;
        if (rule.table().equals("oe_locatable")) {
            root = row.get("root_id");
        } else {
            var parameters = new ArrayList<Object>();
            var matcher = ROOT_PARAMETER.matcher(rule.rootSql());
            while (matcher.find()) {
                parameters.add(row.get(matcher.group(1)));
            }
            root = scalar(connection, "SELECT " + matcher.replaceAll("?"), parameters.toArray());
        }
        if (root == null) {
            return false;
        }
        one(connection, "SELECT id FROM oe_locatable WHERE id=? FOR UPDATE", root);
        return one(connection, "SELECT id FROM oe_version WHERE data_id=?", root) != null;
    }

    static Map<String, Object> one(Connection connection, String sql, Object... parameters) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return null;
                }
                var result = new HashMap<String, Object>();
                for (int i = 1; i <= rows.getMetaData().getColumnCount(); i++) {
                    result.put(rows.getMetaData().getColumnLabel(i).toLowerCase(java.util.Locale.ROOT), rows.getObject(i));
                }
                return result;
            }
        }
    }

    static Map<String, Object> required(Connection connection, String sql, Object... parameters) throws SQLException {
        var row = one(connection, sql, parameters);
        if (row == null) {
            throw violation("Required clinical owner does not exist");
        }
        return row;
    }

    static Object scalar(Connection connection, String sql, Object... parameters) throws SQLException {
        var row = one(connection, sql, parameters);
        return row == null ? null : row.values().iterator().next();
    }

    private static boolean sameCanonicalRow(Map<String, Object> old, Map<String, Object> row) throws SQLException {
        for (String column : old.keySet()) {
            if (!column.endsWith("_utc") && !column.endsWith("_time_status")
                    && !equalValue(old.get(column), row.get(column))) {
                return false;
            }
        }
        return true;
    }

    private static boolean equalValue(Object left, Object right) throws SQLException {
        if (left instanceof Clob a && right instanceof Clob b) {
            if (a.length() != b.length()) {
                return false;
            }
            try (var first = a.getCharacterStream(); var second = b.getCharacterStream()) {
                int character;
                while ((character = first.read()) != -1) {
                    if (character != second.read()) {
                        return false;
                    }
                }
                return second.read() == -1;
            } catch (IOException exception) {
                throw new SQLException("Cannot compare snapshot text", exception);
            }
        }
        return Objects.deepEquals(left, right);
    }

    static SQLException violation(String message) {
        return new SQLException(message, "23514");
    }
}
