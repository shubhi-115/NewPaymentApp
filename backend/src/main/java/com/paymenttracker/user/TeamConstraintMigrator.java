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
        ensureTeamConstraint("APP_USERS", "CK_APP_USERS_TEAM_NAME_ALLOWED");
        ensureTeamConstraint("PAYMENT_RECORDS", "CK_PAYMENT_RECORDS_TEAM_NAME_ALLOWED");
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
