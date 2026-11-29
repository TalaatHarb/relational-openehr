package net.talaatharb.openehr.migration;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;

import liquibase.database.Database;

public class SnapshotRoots extends JdbcMigration {

    @Override
    protected void apply(Connection connection, Database database) throws SQLException {
        var nodes = new HashMap<String, Node>();
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT id, parent_id, ehr_id FROM oe_locatable")) {
            while (rows.next()) {
                nodes.put(rows.getString(1), new Node(rows.getString(2), rows.getString(3)));
            }
        }
        Map<String, String> roots = new HashMap<>();
        for (String id : nodes.keySet()) {
            var path = new ArrayList<String>();
            var visited = new HashSet<String>();
            String current = id;
            while (!roots.containsKey(current)) {
                if (!visited.add(current)) {
                    throw new SQLException("Containment cycle at " + current, "23514");
                }
                Node node = nodes.get(current);
                if (node == null) {
                    throw new SQLException("Missing containment parent " + current, "23514");
                }
                path.add(current);
                if (node.parent == null) {
                    roots.put(current, current);
                    break;
                }
                Node parent = nodes.get(node.parent);
                if (parent == null || !Objects.equals(node.ehr, parent.ehr)) {
                    throw new SQLException("Parent/EHR mismatch at " + current, "23514");
                }
                current = node.parent;
            }
            String root = roots.get(current);
            for (String member : path) {
                roots.put(member, root);
            }
        }
        try (var statement = connection.prepareStatement("UPDATE oe_locatable SET root_id = ? WHERE id = ?")) {
            for (var entry : roots.entrySet()) {
                statement.setString(1, entry.getValue());
                statement.setString(2, entry.getKey());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private record Node(String parent, String ehr) { }
}
