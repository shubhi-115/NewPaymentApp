package com.paymenttracker.user;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class TeamConstraintMigrator implements ApplicationRunner {
    private static final String TEAM_CHECK =
            "TEAM_NAMEIN('IBS','MBS','IMPS','UPI','CBDC','RRB')";

    private final JdbcTemplate jdbc;

    public TeamConstraintMigrator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensureActiveUserColumn();
        ensureUserAuditColumns();
        ensureAuditColumns("PAYMENT_RECORDS", "SUBMITTED_DATE");
        ensureAuditColumns("INVOICES", "INVOICE_DATE");
        ensureTeamConstraint("APP_USERS", "CK_APP_USERS_TEAM_NAME_ALLOWED");
        ensureTeamConstraint("PAYMENT_RECORDS", "CK_PAYMENT_RECORDS_TEAM_NAME_ALLOWED");
    }

    private void ensureActiveUserColumn() {
        jdbc.update("UPDATE APP_USERS SET ACTIVE = 1 WHERE ACTIVE IS NULL");
        jdbc.execute("ALTER TABLE APP_USERS MODIFY (ACTIVE DEFAULT 1 NOT NULL)");
    }

    private void ensureAuditColumns(String tableName, String dateColumn) {
        jdbc.update("UPDATE " + tableName + " SET CREATED_AT = COALESCE(CREATED_AT, CAST("
                + dateColumn + " AS TIMESTAMP)), UPDATED_AT = COALESCE(UPDATED_AT, CREATED_AT, CAST("
                + dateColumn + " AS TIMESTAMP)) WHERE CREATED_AT IS NULL OR UPDATED_AT IS NULL");
        jdbc.execute("ALTER TABLE " + tableName + " MODIFY (CREATED_AT DEFAULT SYSTIMESTAMP NOT NULL)");
        jdbc.execute("ALTER TABLE " + tableName + " MODIFY (UPDATED_AT DEFAULT SYSTIMESTAMP NOT NULL)");
    }

    private void ensureUserAuditColumns() {
        jdbc.update("UPDATE APP_USERS SET CREATED_AT = COALESCE(CREATED_AT, CAST(SYSDATE AS TIMESTAMP)), "
                + "UPDATED_AT = COALESCE(UPDATED_AT, CREATED_AT, CAST(SYSDATE AS TIMESTAMP)) "
                + "WHERE CREATED_AT IS NULL OR UPDATED_AT IS NULL");
        jdbc.execute("ALTER TABLE APP_USERS MODIFY (CREATED_AT DEFAULT SYSTIMESTAMP NOT NULL)");
        jdbc.execute("ALTER TABLE APP_USERS MODIFY (UPDATED_AT DEFAULT SYSTIMESTAMP NOT NULL)");
    }

    private void ensureTeamConstraint(String tableName, String constraintName) {
        List<CheckConstraint> constraints = jdbc.query(
                "SELECT constraint_name, search_condition_vc FROM user_constraints "
                        + "WHERE table_name = ? AND constraint_type = 'C' AND status = 'ENABLED'",
                (result, row) -> new CheckConstraint(
                        result.getString("constraint_name"), result.getString("search_condition_vc")),
                tableName);

        boolean hasCurrentConstraint = false;
        for (CheckConstraint constraint : constraints) {
            String condition = normalize(constraint.condition());
            if (!condition.startsWith("TEAM_NAMEIN(")) continue;
            if (condition.equals(TEAM_CHECK) && !hasCurrentConstraint) {
                hasCurrentConstraint = true;
                continue;
            }
            String safeConstraintName = constraint.name().replace("\"", "\"\"");
            jdbc.execute("ALTER TABLE " + tableName + " DROP CONSTRAINT \"" + safeConstraintName + "\"");
        }

        if (!hasCurrentConstraint) {
            jdbc.execute("ALTER TABLE " + tableName + " ADD CONSTRAINT " + constraintName
                    + " CHECK (TEAM_NAME IN ('IBS','MBS','IMPS','UPI','CBDC','RRB'))");
        }
    }

    private String normalize(String condition) {
        return condition == null ? "" : condition.toUpperCase(Locale.ROOT).replace("\"", "").replaceAll("\\s+", "");
    }

    private record CheckConstraint(String name, String condition) {}
}
