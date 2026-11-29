package net.talaatharb.openehr.migration;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.h2.api.Trigger;

public class H2ClinicalGuard implements Trigger {

    private GuardRules.Rule rule;
    private final List<String> columns = new ArrayList<>();

    @Override
    public void init(Connection connection, String schemaName, String triggerName, String tableName,
                     boolean before, int type) throws SQLException {
        rule = GuardRules.find(tableName.toLowerCase(Locale.ROOT));
        columns.clear();
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT * FROM " + tableName + " WHERE 1=0")) {
            for (int i = 1; i <= rows.getMetaData().getColumnCount(); i++) {
                columns.add(rows.getMetaData().getColumnName(i).toLowerCase(Locale.ROOT));
            }
        }
    }

    @Override
    public void fire(Connection connection, Object[] oldRow, Object[] newRow) throws SQLException {
        Map<String, Object> row = values(newRow);
        TemporalProjections.populate(rule.table(), row);
        ClinicalGuards.validate(connection, rule, values(oldRow), row, true);
        if (newRow != null) {
            for (int i = 0; i < columns.size(); i++) {
                newRow[i] = row.get(columns.get(i));
            }
        }
    }

    private Map<String, Object> values(Object[] row) {
        if (row == null) {
            return null;
        }
        var values = new HashMap<String, Object>();
        for (int i = 0; i < columns.size(); i++) {
            values.put(columns.get(i), row[i]);
        }
        return values;
    }
}
