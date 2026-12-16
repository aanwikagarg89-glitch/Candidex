package database;

import java.io.FileInputStream;
import java.io.IOException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

/**
 * Manages MySQL JDBC connectivity, configuration loading from db.properties,
 * schema initialization using Statement, and resource-safe Connection creation.
 */
public class DBConnectionManager {

    public static final String DB_DRIVER = "com.mysql.cj.jdbc.Driver";
    private static final String PROPERTIES_FILE = "db.properties";

    private static String dbUrl;
    private static String dbUser;
    private static String dbPassword;
    private static boolean configLoaded = false;

    private DBConnectionManager() {
        // Prevent direct instantiation
    }

    /**
     * Loads database URL, username, and password from db.properties using FileInputStream.
     * Avoids hardcoding credentials in source code.
     */
    public static synchronized void loadConfiguration() {
        if (configLoaded) {
            return;
        }
        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream(PROPERTIES_FILE)) {
            props.load(fis);
            String rawUrl = cleanProp(props.getProperty("db.url"));
            if (!rawUrl.isEmpty() && !rawUrl.contains("?")) {
                rawUrl += "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
            }
            dbUrl = rawUrl;
            dbUser = cleanProp(props.getProperty("db.username"));
            dbPassword = cleanProp(props.getProperty("db.password"));
            configLoaded = true;
        } catch (IOException e) {
            System.err.println("  [!] Warning: Could not read " + PROPERTIES_FILE + " (" + e.getMessage() + ").");
            dbUrl = "";
            dbUser = "";
            dbPassword = "";
        }
    }

    private static String cleanProp(String val) {
        if (val == null) {
            return "";
        }
        String trimmed = val.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        return trimmed;
    }

    public static String getDbUrl() {
        loadConfiguration();
        return dbUrl;
    }

    public static String getDbUser() {
        loadConfiguration();
        return dbUser;
    }

    /**
     * Establishes a physical database connection using DriverManager.
     */
    public static Connection getConnection() throws ClassNotFoundException, SQLException {
        loadConfiguration();
        if (dbUrl == null || dbUrl.isEmpty() || dbUser == null || dbUser.isEmpty()) {
            throw new SQLException("Database URL or username is not configured in " + PROPERTIES_FILE);
        }
        Class.forName(DB_DRIVER);
        return DriverManager.getConnection(dbUrl, dbUser, dbPassword);
    }

    /**
     * Checks quietly whether MySQL and candidex_db are currently reachable.
     */
    public static boolean isDatabaseAvailable() {
        try (Connection conn = getConnection()) {
            return conn != null && !conn.isClosed();
        } catch (ClassNotFoundException | SQLException e) {
            return false;
        }
    }

    /**
     * Creates required CANDIDEX tables in MySQL using Statement.executeUpdate()
     * inside a try-with-resources block.
     */
    public static boolean initializeSchema() {
        String createStudentsTable = "CREATE TABLE IF NOT EXISTS students ("
                + "user_id VARCHAR(32) PRIMARY KEY, "
                + "full_name VARCHAR(120) NOT NULL, "
                + "email VARCHAR(120) NOT NULL UNIQUE, "
                + "password VARCHAR(120) NOT NULL, "
                + "phone_number VARCHAR(20) NOT NULL, "
                + "roll_number VARCHAR(40) NOT NULL UNIQUE, "
                + "department VARCHAR(32) NOT NULL, "
                + "cgpa DOUBLE NOT NULL, "
                + "tenth_percentage DOUBLE NOT NULL, "
                + "twelfth_percentage DOUBLE NOT NULL, "
                + "active_backlogs INT NOT NULL DEFAULT 0, "
                + "total_history_backlogs INT NOT NULL DEFAULT 0, "
                + "graduation_year INT NOT NULL, "
                + "skills VARCHAR(500) DEFAULT '', "
                + "placed BOOLEAN NOT NULL DEFAULT FALSE, "
                + "sample_record BOOLEAN NOT NULL DEFAULT FALSE)";

        String createCompaniesTable = "CREATE TABLE IF NOT EXISTS companies ("
                + "user_id VARCHAR(32) PRIMARY KEY, "
                + "company_name VARCHAR(150) NOT NULL, "
                + "email VARCHAR(120) NOT NULL UNIQUE, "
                + "password VARCHAR(120) NOT NULL, "
                + "phone_number VARCHAR(20) NOT NULL, "
                + "industry_domain VARCHAR(120) NOT NULL, "
                + "website_url VARCHAR(255), "
                + "hr_contact_person VARCHAR(120), "
                + "sample_record BOOLEAN NOT NULL DEFAULT FALSE)";

        String createDrivesTable = "CREATE TABLE IF NOT EXISTS placement_drives ("
                + "drive_id VARCHAR(32) PRIMARY KEY, "
                + "company_id VARCHAR(32) NOT NULL, "
                + "company_name VARCHAR(150) NOT NULL, "
                + "job_role VARCHAR(150) NOT NULL, "
                + "job_description TEXT, "
                + "package_ctc_lpa DOUBLE NOT NULL, "
                + "job_location VARCHAR(120) NOT NULL, "
                + "min_cgpa DOUBLE NOT NULL DEFAULT 0.0, "
                + "min_tenth_percentage DOUBLE NOT NULL DEFAULT 0.0, "
                + "min_twelfth_percentage DOUBLE NOT NULL DEFAULT 0.0, "
                + "max_allowed_backlogs INT NOT NULL DEFAULT 0, "
                + "allowed_branches VARCHAR(255) DEFAULT '', "
                + "graduation_batch_year INT NOT NULL DEFAULT 0, "
                + "application_deadline VARCHAR(32) NOT NULL, "
                + "status VARCHAR(32) NOT NULL, "
                + "sample_record BOOLEAN NOT NULL DEFAULT FALSE, "
                + "FOREIGN KEY (company_id) REFERENCES companies(user_id) ON DELETE CASCADE)";

        String createApplicationsTable = "CREATE TABLE IF NOT EXISTS applications ("
                + "application_id VARCHAR(32) PRIMARY KEY, "
                + "student_id VARCHAR(32) NOT NULL, "
                + "student_roll_number VARCHAR(40) NOT NULL, "
                + "student_name VARCHAR(120) NOT NULL, "
                + "drive_id VARCHAR(32) NOT NULL, "
                + "company_name VARCHAR(150) NOT NULL, "
                + "job_role VARCHAR(150) NOT NULL, "
                + "applied_date VARCHAR(32) NOT NULL, "
                + "status VARCHAR(40) NOT NULL, "
                + "remarks VARCHAR(500), "
                + "sample_record BOOLEAN NOT NULL DEFAULT FALSE, "
                + "UNIQUE KEY uq_student_drive (student_id, drive_id), "
                + "FOREIGN KEY (student_id) REFERENCES students(user_id) ON DELETE CASCADE, "
                + "FOREIGN KEY (drive_id) REFERENCES placement_drives(drive_id) ON DELETE CASCADE)";

        String createInterviewsTable = "CREATE TABLE IF NOT EXISTS interviews ("
                + "interview_id VARCHAR(32) PRIMARY KEY, "
                + "application_id VARCHAR(32) NOT NULL, "
                + "round_number INT NOT NULL, "
                + "round_name VARCHAR(120) NOT NULL, "
                + "scheduled_date_time VARCHAR(40) NOT NULL, "
                + "interview_mode VARCHAR(120) NOT NULL, "
                + "status VARCHAR(32) NOT NULL, "
                + "interviewer_feedback VARCHAR(500), "
                + "FOREIGN KEY (application_id) REFERENCES applications(application_id) ON DELETE CASCADE)";

        String createResultsTable = "CREATE TABLE IF NOT EXISTS placement_results ("
                + "result_id VARCHAR(32) PRIMARY KEY, "
                + "student_id VARCHAR(32) NOT NULL, "
                + "student_roll_number VARCHAR(40) NOT NULL, "
                + "student_name VARCHAR(120) NOT NULL, "
                + "company_id VARCHAR(32) NOT NULL, "
                + "company_name VARCHAR(150) NOT NULL, "
                + "drive_id VARCHAR(32) NOT NULL, "
                + "job_role VARCHAR(150) NOT NULL, "
                + "offered_ctc_lpa DOUBLE NOT NULL, "
                + "offer_date VARCHAR(32) NOT NULL, "
                + "offer_letter_reference VARCHAR(64) NOT NULL, "
                + "FOREIGN KEY (student_id) REFERENCES students(user_id) ON DELETE CASCADE)";

        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.executeUpdate(createStudentsTable);
            stmt.executeUpdate(createCompaniesTable);
            stmt.executeUpdate(createDrivesTable);
            stmt.executeUpdate(createApplicationsTable);
            stmt.executeUpdate(createInterviewsTable);
            stmt.executeUpdate(createResultsTable);
            return true;
        } catch (ClassNotFoundException | SQLException e) {
            return false;
        }
    }

    /**
     * Displays database URL structure and driver category metadata loaded from db.properties.
     */
    public static void displayMetadata() {
        loadConfiguration();
        System.out.println("================================================================");
        System.out.println("              JDBC ARCHITECTURE & URL METADATA                  ");
        System.out.println("================================================================");
        System.out.printf("Config Source     : %s%n", PROPERTIES_FILE);
        System.out.printf("JDBC Driver Class : %s%n", DB_DRIVER);
        System.out.printf("Driver Category   : Type 4 (Pure Java Thin Driver)%n");
        System.out.printf("Database Engine   : MySQL RDBMS%n");
        System.out.printf("Configured URL    : %s%n", dbUrl);
        System.out.printf("Configured User   : %s%n", dbUser);
        System.out.println("================================================================");
    }

    /**
     * Diagnostic method to test physical database connectivity using try-with-resources.
     */
    public static boolean testConnection() {
        loadConfiguration();
        System.out.println("================================================================");
        System.out.println("             TESTING MYSQL DATABASE CONNECTIVITY                ");
        System.out.println("================================================================");
        System.out.println("Initiating JDBC Connection handshake via DriverManager...");
        System.out.printf("Target URL: %s%n", dbUrl);

        try (Connection connection = getConnection()) {
            if (connection != null && !connection.isClosed()) {
                DatabaseMetaData metaData = connection.getMetaData();
                System.out.println("  ✔ Connection Successfully Established!");
                System.out.printf("  Database Product : %s %s%n", metaData.getDatabaseProductName(), metaData.getDatabaseProductVersion());
                System.out.printf("  Driver Name      : %s %s%n", metaData.getDriverName(), metaData.getDriverVersion());
                System.out.printf("  Active Catalog   : %s%n", connection.getCatalog());
                System.out.printf("  Auto-Commit Mode : %b%n", connection.getAutoCommit());
                System.out.println("  Connection closed automatically via try-with-resources.");
                System.out.println("================================================================");
                return true;
            }
        } catch (ClassNotFoundException e) {
            System.err.println("  [!] Driver Loading Error: MySQL JDBC Driver class not found on classpath.");
            System.err.println("      Ensure 'lib/mysql-connector-j-*.jar' is included on the classpath.");
        } catch (SQLException e) {
            System.err.printf("  [!] SQL / Connection Handshake Failed: %s%n", e.getMessage());
            System.err.printf("      SQL State: %s | Error Code: %d%n", e.getSQLState(), e.getErrorCode());
        }
        System.out.println("================================================================");
        return false;
    }

    /**
     * Viva-oriented educational breakdown of the JDBC architecture and CRUD flow.
     */
    public static void printJdbcVivaArchitecture() {
        System.out.println("================================================================");
        System.out.println("              JDBC ARCHITECTURAL & CRUD GUIDE                   ");
        System.out.println("================================================================");
        System.out.println("1. JDBC ARCHITECTURE LAYERS:");
        System.out.println("   [CANDIDEX Java App] -> [JDBC API] -> [DriverManager] -> [Type 4 Driver] -> [MySQL]");
        System.out.println();
        System.out.println("2. STATEMENT VS PREPAREDSTATEMENT:");
        System.out.println("   - Statement         : Used for static DDL (CREATE TABLE) and fixed queries.");
        System.out.println("   - PreparedStatement : Pre-compiled SQL with '?' placeholders; prevents SQL injection.");
        System.out.println();
        System.out.println("3. EXECUTION & CURSOR METHODS:");
        System.out.println("   - executeQuery()    : Runs SELECT queries and returns a scrollable ResultSet cursor.");
        System.out.println("   - executeUpdate()   : Runs INSERT, UPDATE, DELETE, DDL and returns affected row count.");
        System.out.println("   - Typed Getters     : rs.getString(), rs.getInt(), rs.getDouble(), rs.getBoolean().");
        System.out.println("   - try-with-resources: Automatically closes ResultSet, PreparedStatement, Connection.");
        System.out.println("================================================================");
    }
}
