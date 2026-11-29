package net.talaatharb.openehr.migration;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import liquibase.database.Database;

public class OwnershipGuards extends JdbcMigration {

    private String phase = "ownership";
    private boolean revert;

    public void setPhase(String phase) {
        this.phase = phase;
    }

    public void setRevert(String revert) {
        this.revert = Boolean.parseBoolean(revert);
    }

    private List<GuardRules.Rule> rules() throws SQLException {
        return switch (phase) {
            case "ownership" -> GuardRules.OWNERSHIP;
            case "versions" -> List.of(GuardRules.VERSION);
            case "care" -> List.of(GuardRules.CARE);
            default -> throw new SQLException("Unknown guard phase " + phase);
        };
    }

    @Override
    protected void apply(Connection connection, Database database) throws SQLException {
        if (revert) {
            undo(connection, database);
            return;
        }
        String dialect = database.getShortName();
        if (!List.of("h2", "postgresql", "mysql").contains(dialect)) {
            throw new SQLException("Unsupported clinical guard database " + dialect);
        }
        for (var rule : rules()) {
            if (!phase.equals("versions")) {
                validateExisting(connection, rule);
            }
            try (var statement = connection.createStatement()) {
                if (dialect.equals("h2")) {
                    statement.execute("CREATE TRIGGER " + name(rule) + " BEFORE INSERT, UPDATE, DELETE ON "
                            + rule.table() + " FOR EACH ROW CALL '" + H2ClinicalGuard.class.getName() + "'");
                } else if (dialect.equals("postgresql")) {
                    statement.execute(postgres(connection, rule));
                    statement.execute("CREATE TRIGGER " + name(rule) + " BEFORE INSERT OR UPDATE OR DELETE ON "
                            + rule.table() + " FOR EACH ROW EXECUTE FUNCTION " + name(rule) + "()");
                } else {
                    for (String event : List.of("INSERT", "UPDATE", "DELETE")) {
                        statement.execute(mysql(connection, rule, event));
                    }
                }
            }
        }
    }

    @Override
    protected void undo(Connection connection, Database database) throws SQLException {
        for (var rule : rules()) {
            try (var statement = connection.createStatement()) {
                if (database.getShortName().equals("postgresql")) {
                    statement.execute("DROP TRIGGER " + name(rule) + " ON " + rule.table());
                    statement.execute("DROP FUNCTION " + name(rule) + "()");
                } else if (database.getShortName().equals("mysql")) {
                    for (String event : List.of("i", "u", "d")) {
                        statement.execute("DROP TRIGGER " + name(rule) + "_" + event);
                    }
                } else {
                    statement.execute("DROP TRIGGER " + name(rule));
                }
            }
        }
    }

    private void validateExisting(Connection connection, GuardRules.Rule rule) throws SQLException {
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT * FROM " + rule.table())) {
            while (rows.next()) {
                var row = new HashMap<String, Object>();
                for (int i = 1; i <= rows.getMetaData().getColumnCount(); i++) {
                    row.put(rows.getMetaData().getColumnName(i).toLowerCase(Locale.ROOT), rows.getObject(i));
                }
                ClinicalGuards.validate(connection, rule, null, row, false);
            }
        }
    }

    private String postgres(Connection connection, GuardRules.Rule rule) throws SQLException {
        return "CREATE FUNCTION " + name(rule) + "() RETURNS trigger LANGUAGE plpgsql AS $guard$ "
                + "DECLARE v_root varchar(36); v_ehr varchar(36); v_parent varchar(36); v_type varchar(64);"
                + "v_lock varchar(36); v_uid varchar(255); v_owner_type varchar(64); v_contribution_ehr varchar(36);"
                + "v_head varchar(255); v_revision integer; v_head_revision integer; v_state varchar(64); BEGIN "
                + "IF TG_OP='DELETE' THEN " + deletion(rule, false) + " RETURN OLD; END IF; "
                + TemporalProjections.sql(connection, rule.table(), false) + insertion(rule, false)
                + "IF TG_OP='INSERT' OR NOT (" + equalColumns(connection, rule, false) + ") THEN "
                + freeze(rule, "NEW", false)
                + "IF TG_OP='UPDATE' THEN " + freeze(rule, "OLD", false) + " END IF; END IF; "
                + "RETURN NEW; END $guard$";
    }

    private String mysql(Connection connection, GuardRules.Rule rule, String event) throws SQLException {
        String declarations = "DECLARE v_root varchar(36); DECLARE v_ehr varchar(36); DECLARE v_parent varchar(36);"
                + "DECLARE v_type varchar(64); DECLARE v_lock varchar(36); DECLARE v_uid varchar(255);"
                + "DECLARE v_owner_type varchar(64); DECLARE v_contribution_ehr varchar(36);"
                + "DECLARE v_head varchar(255); DECLARE v_revision integer; DECLARE v_head_revision integer;"
                + "DECLARE v_state varchar(64); ";
        String body = event.equals("DELETE") ? deletion(rule, true)
                : TemporalProjections.sql(connection, rule.table(), true) + insertionForEvent(rule, true, event)
                + (event.equals("UPDATE") ? "IF NOT (" + equalColumns(connection, rule, true) + ") THEN " : "")
                + freeze(rule, "NEW", true)
                + (event.equals("UPDATE") ? freeze(rule, "OLD", true) + "END IF; " : "");
        return "CREATE TRIGGER " + name(rule) + "_" + event.substring(0, 1).toLowerCase(Locale.ROOT)
                + " BEFORE " + event + " ON " + rule.table() + " FOR EACH ROW BEGIN " + declarations + body + "END";
    }

    private String insertion(GuardRules.Rule rule, boolean mysql) {
        if (rule.table().equals("oe_version")) {
            return "IF TG_OP='UPDATE' THEN " + error("Versions are append-only", false) + " END IF; "
                    + versionInsert(false);
        }
        if (rule.table().equals("oe_attestation")) {
            return "IF TG_OP='UPDATE' THEN " + error("Attestations are append-only", false) + " END IF; ";
        }
        return insertionForEvent(rule, mysql, "POSTGRES");
    }

    private String insertionForEvent(GuardRules.Rule rule, boolean mysql, String event) {
        if (rule.table().equals("oe_version")) {
            return event.equals("UPDATE") ? error("Versions are append-only", mysql) : versionInsert(mysql);
        }
        if (rule.table().equals("oe_attestation")) {
            return event.equals("UPDATE") ? error("Attestations are append-only", mysql) : "";
        }
        String sql = "";
        if (rule.table().equals("oe_locatable")) {
            sql = "SET v_root=NEW.id; IF NEW.parent_id IS NOT NULL THEN "
                    + "SELECT root_id,ehr_id INTO v_root,v_ehr FROM oe_locatable WHERE id=NEW.parent_id; "
                    + condition("v_root IS NULL OR NOT (" + equal("NEW.ehr_id", "v_ehr", mysql) + ")",
                    "Child and parent must have identical EHR ownership", mysql) + "END IF; ";
            if (!event.equals("INSERT")) {
                String updateCondition = event.equals("POSTGRES") ? "TG_OP='UPDATE' AND " : "";
                sql += condition(updateCondition + "(NOT (" + equal("NEW.rm_type", "OLD.rm_type", mysql)
                                + ") OR NOT (" + equal("NEW.ehr_id", "OLD.ehr_id", mysql) + "))",
                        "LOCATABLE RM type and EHR ownership cannot change", mysql);
                sql += condition(updateCondition + "NOT (" + equal("NEW.parent_id", "OLD.parent_id", mysql)
                                + ") AND EXISTS (SELECT 1 FROM oe_locatable WHERE parent_id=OLD.id)",
                        "Cannot reparent a non-leaf subtree", mysql);
                sql += condition(updateCondition + equal("NEW.parent_id", "OLD.parent_id", mysql)
                                + " AND NOT (" + equal("NEW.root_id", "v_root", mysql) + ")",
                        "root_id is database-maintained", mysql);
            }
            sql += "SET NEW.root_id=v_root; ";
            if (!mysql) {
                sql = sql.replace("SET v_root=", "v_root:=").replace("SET NEW.root_id=", "NEW.root_id:=");
            }
        } else if (rule.located()) {
            sql = "SELECT rm_type,parent_id,root_id INTO v_type,v_parent,v_root FROM oe_locatable WHERE id=NEW.id; ";
            String wrongType = "v_type IS NULL";
            if (!rule.allowedTypes().isEmpty()) {
                wrongType += " OR v_type NOT IN (" + rule.allowedTypes().stream().sorted()
                        .map(type -> "'" + type + "'").collect(Collectors.joining(",")) + ")";
            }
            sql += condition(wrongType, rule.table() + " has the wrong LOCATABLE RM type", mysql);
            if (rule.owner() != null) {
                sql += condition("NOT (" + equal("NEW." + rule.owner(),
                                rule.rootOwner() ? "v_root" : "v_parent", mysql) + ")",
                        rule.table() + " owner does not match containment", mysql);
            }
            if (List.of("oe_composition", "oe_ehr_status").contains(rule.table())) {
                sql += condition("v_parent IS NOT NULL", "Clinical snapshot must be a root", mysql);
            }
        }
        if (rule.table().equals(GuardRules.CARE.table())) {
            sql += condition("NOT EXISTS (SELECT 1 FROM oe_entry WHERE id=NEW.id AND action_time_utc IS NOT NULL)",
                    "Linked care actions need a fully projected offset date-time", mysql);
        }
        if (rule.table().equals("oe_element")) {
            sql += mysql ? "SELECT id INTO v_lock FROM oe_data_value WHERE id=NEW.value_id FOR UPDATE; "
                    : "PERFORM id FROM oe_data_value WHERE id=NEW.value_id FOR UPDATE; ";
        }
        return sql;
    }

    private String deletion(GuardRules.Rule rule, boolean mysql) {
        if (List.of("oe_version", "oe_attestation").contains(rule.table())) {
            return error("Versions and attestations are append-only", mysql);
        }
        return freeze(rule, "OLD", mysql);
    }

    private String freeze(GuardRules.Rule rule, String row, boolean mysql) {
        String predicate;
        if (rule.table().equals("oe_versioned_object")) {
            predicate = "EXISTS (SELECT 1 FROM oe_version WHERE versioned_object_id=" + row + ".id)";
        } else if (rule.table().equals("oe_contribution")) {
            predicate = "EXISTS (SELECT 1 FROM oe_version WHERE contribution_id=" + row + ".id)";
        } else if (rule.rootSql() != null && !rule.table().equals("oe_version")) {
            String expression = rule.rootSql().replace("{row}", row);
            String lock = mysql
                    ? "SET v_root=" + expression + "; SELECT id INTO v_lock FROM oe_locatable WHERE id=v_root FOR UPDATE; "
                    : "v_root:=" + expression + "; PERFORM id FROM oe_locatable WHERE id=v_root FOR UPDATE; ";
            return lock + condition("EXISTS (SELECT 1 FROM oe_version WHERE data_id=v_root)",
                    "Committed snapshot is immutable", mysql);
        } else {
            return "";
        }
        return condition(predicate, "Committed snapshot metadata is immutable", mysql);
    }

    private String versionInsert(boolean mysql) {
        String part1 = mysql ? "SUBSTRING_INDEX(NEW.version_uid,'::',1)" : "split_part(NEW.version_uid,'::',1)";
        String part2 = mysql ? "SUBSTRING_INDEX(SUBSTRING_INDEX(NEW.version_uid,'::',2),'::',-1)"
                : "split_part(NEW.version_uid,'::',2)";
        String tail = mysql ? "SUBSTRING_INDEX(NEW.version_uid,'::',-1)" : "split_part(NEW.version_uid,'::',3)";
        String validRevision = mysql ? tail + " REGEXP '^[1-9][0-9]{0,8}$'" : tail + " ~ '^[1-9][0-9]{0,8}$'";
        String sql = "SELECT uid_value,ehr_id,object_type INTO v_uid,v_ehr,v_owner_type FROM oe_versioned_object"
                + " WHERE id=NEW.versioned_object_id FOR UPDATE; "
                + condition("v_uid IS NULL OR " + part1 + "<>v_uid OR " + part2 + "='' OR NOT (" + validRevision
                                + ") OR (CHAR_LENGTH(NEW.version_uid)-CHAR_LENGTH(REPLACE(NEW.version_uid,'::','')))<>4",
                        "Expected object UID::system::positive linear revision", mysql)
                + (mysql ? "SET v_revision=CAST(" + tail + " AS UNSIGNED); "
                : "v_revision:=CAST(" + tail + " AS INTEGER); ")
                + condition("NEW.revision IS NOT NULL AND NEW.revision<>v_revision", "Revision disagrees with UID", mysql)
                + (mysql ? "SET NEW.revision=v_revision; " : "NEW.revision:=v_revision; ")
                + "SELECT version_uid,revision,lifecycle_state_code INTO v_head,v_head_revision,v_state FROM oe_version"
                + " WHERE versioned_object_id=NEW.versioned_object_id ORDER BY revision DESC LIMIT 1 FOR UPDATE; "
                + condition("(v_head IS NULL AND (v_revision<>1 OR NEW.preceding_version_uid IS NOT NULL))"
                                + " OR (v_head IS NOT NULL AND (NOT (" + equal("NEW.preceding_version_uid", "v_head", mysql)
                                + ") OR v_revision<>v_head_revision+1 OR v_state='523'))",
                        "Stale edit or unsupported branch or restoration", mysql)
                + condition("NEW.lifecycle_state_code NOT IN ('532','553','523')"
                                + " OR (NEW.lifecycle_state_code='523' AND NEW.data_id IS NOT NULL)"
                                + " OR (NEW.lifecycle_state_code<>'523' AND NEW.data_id IS NULL)",
                        "Deletion needs a data-free tombstone; other states need data", mysql)
                + "SELECT ehr_id INTO v_contribution_ehr FROM oe_contribution WHERE id=NEW.contribution_id FOR UPDATE; "
                + condition("NOT (" + equal("v_contribution_ehr", "v_ehr", mysql) + ")",
                        "Contribution and versioned object EHR mismatch", mysql)
                + "IF NEW.data_id IS NOT NULL THEN SELECT root_id,parent_id,ehr_id,rm_type"
                + " INTO v_root,v_parent,v_contribution_ehr,v_type FROM oe_locatable WHERE id=NEW.data_id FOR UPDATE; "
                + condition("v_root IS NULL OR v_root<>NEW.data_id OR v_parent IS NOT NULL OR NOT ("
                                + equal("v_contribution_ehr", "v_ehr", mysql) + ") OR NOT (v_type=v_owner_type"
                                + " OR (v_owner_type='PARTY' AND v_type IN ('PERSON','ORGANISATION','GROUP','AGENT','ROLE')))",
                        "Version data must be a root of the correct type and EHR", mysql) + "END IF; ";
        return sql;
    }

    private String equalColumns(Connection connection, GuardRules.Rule rule, boolean mysql) throws SQLException {
        var comparisons = new ArrayList<String>();
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT * FROM " + rule.table() + " WHERE 1=0")) {
            for (int i = 1; i <= rows.getMetaData().getColumnCount(); i++) {
                String column = rows.getMetaData().getColumnName(i).toLowerCase(Locale.ROOT);
                if (!column.endsWith("_utc") && !column.endsWith("_time_status")) {
                    comparisons.add(mysql ? "(CAST(OLD." + column + " AS BINARY) <=> CAST(NEW." + column + " AS BINARY))"
                            : "OLD." + column + " IS NOT DISTINCT FROM NEW." + column);
                }
            }
        }
        return String.join(" AND ", comparisons);
    }

    private String equal(String left, String right, boolean mysql) {
        return mysql ? left + " <=> " + right : left + " IS NOT DISTINCT FROM " + right;
    }

    private String condition(String predicate, String message, boolean mysql) {
        return "IF " + predicate + " THEN " + error(message, mysql) + "END IF; ";
    }

    private String error(String message, boolean mysql) {
        return mysql ? "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='" + message + "'; "
                : "RAISE EXCEPTION '" + message + "' USING ERRCODE='23514'; ";
    }

    private String name(GuardRules.Rule rule) {
        return "oe_guard_" + rule.table().substring(3);
    }
}
