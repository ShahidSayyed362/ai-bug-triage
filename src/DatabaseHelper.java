import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;

/**
 * Handles all JDBC connections and CRUD operations against the MySQL `ai_triage_db` database.
 */
public class DatabaseHelper {

    // Configurable MySQL connection settings (update USER and PASSWORD for your local MySQL instance)
    private static final String DB_URL =
            "jdbc:mysql://localhost:3306/ai_triage_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    private static final String USER = "root";
    private static final String PASSWORD = "your_mysql_password";

    static {
        try {
            // Explicitly load the MySQL Connector/J driver class
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            System.err.println("[DatabaseHelper] MySQL JDBC Driver not found. "
                    + "Ensure mysql-connector-j JAR is in the lib/ folder and included on the classpath.");
        }
    }

    /**
     * Opens a new JDBC connection to the configured MySQL database.
     */
    private static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(
                DB_URL,
                getConfig("DB_USER", USER),
                getConfig("DB_PASSWORD", PASSWORD));
    }

    /**
     * Resolves a configuration value from OS environment variables, then a local `.env` file,
     * falling back to the provided default constant.
     */
    public static String getConfig(String key, String fallback) {
        String envVal = System.getenv(key);
        if (envVal != null && !envVal.isBlank()) {
            return envVal.trim();
        }
        for (Path envPath : new Path[] { Path.of(".env"), Path.of("ai-bug-triage", ".env") }) {
            if (Files.isRegularFile(envPath)) {
                try {
                    for (String line : Files.readAllLines(envPath)) {
                        String trimmed = line.trim();
                        if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                            continue;
                        }
                        int eqIdx = trimmed.indexOf('=');
                        if (eqIdx > 0 && trimmed.substring(0, eqIdx).trim().equals(key)) {
                            String val = trimmed.substring(eqIdx + 1).trim();
                            if ((val.startsWith("\"") && val.endsWith("\""))
                                    || (val.startsWith("'") && val.endsWith("'"))) {
                                val = val.substring(1, val.length() - 1);
                            }
                            if (!val.isBlank()) {
                                return val;
                            }
                        }
                    }
                } catch (IOException ignored) {
                    // Fall back to default if .env cannot be read
                }
            }
        }
        return fallback;
    }

    /**
     * Inserts a new support ticket and its AI triage analysis into the `tickets` table.
     *
     * @return the auto-generated ticket ID
     */
    public static int insertTicket(String title, String description, String severity, String aiAnalysis)
            throws SQLException {
        String sql = "INSERT INTO tickets (title, description, severity, ai_analysis, status) "
                   + "VALUES (?, ?, ?, ?, 'OPEN')";

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            stmt.setString(1, title);
            stmt.setString(2, description);
            stmt.setString(3, severity);
            stmt.setString(4, aiAnalysis);

            int affectedRows = stmt.executeUpdate();
            if (affectedRows == 0) {
                throw new SQLException("Inserting ticket failed, no rows affected.");
            }

            try (ResultSet keys = stmt.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
                throw new SQLException("Inserting ticket failed, no ID obtained.");
            }
        }
    }

    /**
     * Retrieves all tickets ordered by newest first (`id DESC`) and serializes them
     * into a properly escaped JSON array string without external JSON libraries.
     */
    public static String getAllTicketsJson() throws SQLException {
        String sql = "SELECT id, title, description, severity, ai_analysis, status, created_at "
                   + "FROM tickets ORDER BY id DESC";

        StringBuilder json = new StringBuilder("[");

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {

            boolean first = true;
            while (rs.next()) {
                if (!first) {
                    json.append(",");
                }
                first = false;

                int id = rs.getInt("id");
                String title = rs.getString("title");
                String description = rs.getString("description");
                String severity = rs.getString("severity");
                String aiAnalysis = rs.getString("ai_analysis");
                String status = rs.getString("status");
                Timestamp createdAt = rs.getTimestamp("created_at");
                String createdAtStr = (createdAt != null) ? createdAt.toInstant().toString() : "";

                json.append("{")
                    .append("\"id\":").append(id).append(",")
                    .append("\"title\":\"").append(escapeJson(title)).append("\",")
                    .append("\"description\":\"").append(escapeJson(description)).append("\",")
                    .append("\"severity\":\"").append(escapeJson(severity)).append("\",")
                    .append("\"ai_analysis\":\"").append(escapeJson(aiAnalysis)).append("\",")
                    .append("\"status\":\"").append(escapeJson(status)).append("\",")
                    .append("\"created_at\":\"").append(escapeJson(createdAtStr)).append("\"")
                    .append("}");
            }
        }

        json.append("]");
        return json.toString();
    }

    /**
     * Updates the status of a ticket (e.g., to "RESOLVED") by its ID.
     *
     * @return true if a matching ticket was found and updated, false otherwise
     */
    public static boolean updateTicketStatus(int id, String status) throws SQLException {
        String sql = "UPDATE tickets SET status = ? WHERE id = ?";

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setString(1, status);
            stmt.setInt(2, id);
            return stmt.executeUpdate() > 0;
        }
    }

    /**
     * Deletes a ticket permanently from the database by its ID.
     *
     * @return true if a matching ticket was found and deleted, false otherwise
     */
    public static boolean deleteTicket(int id) throws SQLException {
        String sql = "DELETE FROM tickets WHERE id = ?";

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setInt(1, id);
            return stmt.executeUpdate() > 0;
        }
    }

    /**
     * Escapes special characters so any string can be safely embedded inside a JSON string literal.
     */
    public static String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"'  -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}

