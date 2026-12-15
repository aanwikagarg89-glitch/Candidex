package utils;

/**
 * Thread-safe identifier sequence generator for domain entities.
 * Generates enterprise IDs like STU-1001, CMP-1001, DRV-1001, etc.
 * Automatically advances counters when records are loaded from MySQL or CSV.
 */
public final class IdGenerator {

    private static int studentCounter = 1002;
    private static int adminCounter = 1000;
    private static int companyCounter = 1002;
    private static int driveCounter = 1002;
    private static int applicationCounter = 1000;
    private static int interviewCounter = 1000;
    private static int resultCounter = 1000;

    private IdGenerator() {
        // Prevent instantiation
    }

    public static synchronized String generateStudentId() {
        return "STU-" + (++studentCounter);
    }

    public static synchronized String generateAdminId() {
        return "ADM-" + (++adminCounter);
    }

    public static synchronized String generateCompanyId() {
        return "CMP-" + (++companyCounter);
    }

    public static synchronized String generateDriveId() {
        return "DRV-" + (++driveCounter);
    }

    public static synchronized String generateApplicationId() {
        return "APP-" + (++applicationCounter);
    }

    public static synchronized String generateInterviewId() {
        return "INT-" + (++interviewCounter);
    }

    public static synchronized String generateResultId() {
        return "OFFER-" + (++resultCounter);
    }

    public static synchronized void syncFromExistingId(String id) {
        if (id == null) return;
        int dash = id.lastIndexOf('-');
        if (dash < 0 || dash == id.length() - 1) return;
        try {
            int num = Integer.parseInt(id.substring(dash + 1));
            if (id.startsWith("STU-") && num > studentCounter) studentCounter = num;
            else if (id.startsWith("ADM-") && num > adminCounter) adminCounter = num;
            else if (id.startsWith("CMP-") && num > companyCounter) companyCounter = num;
            else if (id.startsWith("DRV-") && num > driveCounter) driveCounter = num;
            else if (id.startsWith("APP-") && num > applicationCounter) applicationCounter = num;
            else if (id.startsWith("INT-") && num > interviewCounter) interviewCounter = num;
            else if (id.startsWith("OFFER-") && num > resultCounter) resultCounter = num;
        } catch (NumberFormatException ignored) {
            // Non-numeric suffix; skip sync
        }
    }
}
