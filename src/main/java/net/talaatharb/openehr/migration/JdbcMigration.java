package net.talaatharb.openehr.migration;

import java.sql.Connection;
import java.sql.SQLException;

import liquibase.change.custom.CustomTaskChange;
import liquibase.change.custom.CustomTaskRollback;
import liquibase.database.Database;
import liquibase.database.jvm.JdbcConnection;
import liquibase.exception.CustomChangeException;
import liquibase.exception.ValidationErrors;
import liquibase.resource.ResourceAccessor;

public abstract class JdbcMigration implements CustomTaskChange, CustomTaskRollback {

    @Override
    public final void execute(Database database) throws CustomChangeException {
        try {
            apply(((JdbcConnection) database.getConnection()).getUnderlyingConnection(), database);
        } catch (SQLException exception) {
            throw new CustomChangeException(getClass().getSimpleName() + ": " + exception.getMessage(), exception);
        }
    }

    @Override
    public final void rollback(Database database) throws CustomChangeException {
        try {
            undo(((JdbcConnection) database.getConnection()).getUnderlyingConnection(), database);
        } catch (SQLException exception) {
            throw new CustomChangeException("Rollback " + getClass().getSimpleName(), exception);
        }
    }

    protected abstract void apply(Connection connection, Database database) throws SQLException;

    protected void undo(Connection connection, Database database) throws SQLException {
        // Data backfills have no independent inverse; their containing migrations remove the new columns.
    }

    @Override
    public String getConfirmationMessage() {
        return "Applied " + getClass().getSimpleName();
    }

    @Override
    public void setUp() {
    }

    @Override
    public void setFileOpener(ResourceAccessor resourceAccessor) {
    }

    @Override
    public ValidationErrors validate(Database database) {
        return new ValidationErrors();
    }
}
