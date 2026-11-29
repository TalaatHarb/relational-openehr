package net.talaatharb.openehr.migration;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import liquibase.database.Database;

public class TemporalProjections extends JdbcMigration {

    private static final String FULL = "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}"
            + "([.][0-9]{1,9})?(Z|[+-][0-9]{2}:[0-9]{2})";
    private static final String HIGH_PRECISION = ".*[.][0-9]{7,9}(Z|[+-][0-9]{2}:[0-9]{2})";
    private static final String LOCAL = "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}([.][0-9]{1,9})?";
    private static final String PARTIAL = "[0-9]{4}(-[0-9]{2})?(-[0-9]{2})?(T[0-9]{2}(:[0-9]{2})?)?";
    private static final List<Field> FIELDS = List.of(
            new Field("oe_event_context", "start_time", "start_time"),
            new Field("oe_event_context", "end_time", "end_time"),
            new Field("oe_event", "time_value", "event_time"),
            new Field("oe_history", "origin", "origin"),
            new Field("oe_entry", "action_time", "action_time"),
            new Field("oe_data_value", "temporal_value", "temporal"));

    record Field(String table, String lexical, String prefix) {
        String utc() { return prefix + "_utc"; }
        String status() { return prefix + (prefix.endsWith("_time") ? "_status" : "_time_status"); }
    }

    record Projection(LocalDateTime utc, String status) { }

    static void populate(String table, Map<String, Object> row) throws SQLException {
        if (row == null) {
            return;
        }
        for (Field field : FIELDS) {
            if (field.table.equals(table) && row.containsKey(field.utc())) {
                Projection projection = table.equals("oe_data_value") && !"DV_DATE_TIME".equals(row.get("rm_type"))
                        ? new Projection(null, "NOT_APPLICABLE") : project((String) row.get(field.lexical));
                row.put(field.utc(), projection.utc);
                row.put(field.status(), projection.status);
            }
        }
    }

    private static Projection project(String lexical) throws SQLException {
        if (lexical == null) {
            return new Projection(null, "ABSENT");
        }
        if (lexical.matches(FULL)) {
            try {
                var time = OffsetDateTime.parse(lexical);
                return lexical.matches(HIGH_PRECISION) ? new Projection(null, "SUBMICROSECOND")
                        : new Projection(LocalDateTime.ofInstant(time.toInstant(), ZoneOffset.UTC), "EXACT");
            } catch (DateTimeException exception) {
                throw new SQLException("Invalid offset date-time: " + lexical, "23514", exception);
            }
        }
        return new Projection(null, lexical.matches(LOCAL) ? "UNZONED"
                : lexical.matches(PARTIAL) ? "PARTIAL" : "UNSUPPORTED_FORMAT");
    }

    @Override
    protected void apply(Connection connection, Database database) throws SQLException {
        for (Field field : FIELDS) {
            try (var statement = connection.createStatement();
                 var rows = statement.executeQuery("SELECT id," + field.lexical
                         + (field.table.equals("oe_data_value") ? ",rm_type" : "") + " FROM " + field.table);
                 var update = connection.prepareStatement("UPDATE " + field.table + " SET "
                         + field.utc() + "=?," + field.status() + "=? WHERE id=?")) {
                while (rows.next()) {
                    Projection projection = field.table.equals("oe_data_value")
                            && !"DV_DATE_TIME".equals(rows.getString("rm_type"))
                            ? new Projection(null, "NOT_APPLICABLE") : project(rows.getString(field.lexical));
                    update.setObject(1, projection.utc);
                    update.setString(2, projection.status);
                    update.setString(3, rows.getString("id"));
                    update.addBatch();
                }
                update.executeBatch();
            }
        }
    }

    static String sql(Connection connection, String table, boolean mysql) throws SQLException {
        var result = new StringBuilder();
        for (Field field : FIELDS) {
            if (!field.table.equals(table)) {
                continue;
            }
            try (var statement = connection.createStatement();
                 var rows = statement.executeQuery("SELECT * FROM " + table + " WHERE 1=0")) {
                boolean present = false;
                for (int i = 1; i <= rows.getMetaData().getColumnCount(); i++) {
                    present |= field.utc().equalsIgnoreCase(rows.getMetaData().getColumnName(i));
                }
                if (!present) {
                    continue;
                }
            }
            String value = "NEW." + field.lexical;
            String state = "CASE "
                    + (table.equals("oe_data_value") ? "WHEN NEW.rm_type<>'DV_DATE_TIME' THEN 'NOT_APPLICABLE' " : "")
                    + "WHEN " + value + " IS NULL THEN 'ABSENT' "
                    + "WHEN " + matches(value, HIGH_PRECISION, mysql) + " THEN 'SUBMICROSECOND' "
                    + "WHEN " + matches(value, FULL, mysql) + " THEN 'EXACT' "
                    + "WHEN " + matches(value, LOCAL, mysql) + " THEN 'UNZONED' "
                    + "WHEN " + matches(value, PARTIAL, mysql) + " THEN 'PARTIAL' ELSE 'UNSUPPORTED_FORMAT' END";
            String normalized;
            if (mysql) {
                String local = "LEFT(" + value + ",CHAR_LENGTH(" + value + ")-IF(RIGHT(" + value + ",1)='Z',1,6))";
                normalized = "CONVERT_TZ(STR_TO_DATE(" + local + ",IF(LOCATE('.'," + local
                        + ")>0,'%Y-%m-%dT%H:%i:%s.%f','%Y-%m-%dT%H:%i:%s')),IF(RIGHT(" + value
                        + ",1)='Z','+00:00',RIGHT(" + value + ",6)),'+00:00')";
            } else {
                normalized = "(CAST(" + value + " AS timestamp with time zone) AT TIME ZONE 'UTC')";
            }
            result.append(assign(field.status(), state, mysql))
                    .append(assign(field.utc(), "NULL", mysql))
                    .append("IF NEW.").append(field.status()).append("='EXACT' THEN ")
                    .append(assign(field.utc(), normalized, mysql))
                    .append("IF NEW.").append(field.utc()).append(" IS NULL THEN ")
                    .append(mysql ? "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Invalid offset date-time'; "
                            : "RAISE EXCEPTION 'Invalid offset date-time' USING ERRCODE='23514'; ")
                    .append("END IF; END IF; ");
        }
        return result.toString();
    }

    private static String assign(String column, String expression, boolean mysql) {
        return mysql ? "SET NEW." + column + "=" + expression + "; " : "NEW." + column + ":=" + expression + "; ";
    }

    private static String matches(String value, String regex, boolean mysql) {
        return mysql ? "REGEXP_LIKE(" + value + ",'^" + regex + "$','c')"
                : value + " ~ '^" + regex + "$'";
    }
}
