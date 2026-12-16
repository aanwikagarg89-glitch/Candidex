package repository;

import database.DBConnectionManager;
import model.Application;
import model.Interview;
import model.PlacementResult;
import model.enums.ApplicationStatus;
import model.enums.InterviewStatus;
import utils.IdGenerator;

import java.sql.*;
import java.util.*;

/**
 * Unified recruitment repository managing applications, interview rounds,
 * composite uniqueness constraints, and placement offers, synchronized with MySQL JDBC CRUD.
 */
public class ApplicationRepository {

    private final Map<String, Application> applicationById = new LinkedHashMap<>();
    private final Set<String> studentDriveCompositeKeys = new HashSet<>();
    private final Map<String, Interview> interviewById = new LinkedHashMap<>();
    private final Map<String, PlacementResult> resultById = new LinkedHashMap<>();
    private final Map<String, PlacementResult> resultByStudentId = new HashMap<>();
    private boolean dbSyncEnabled = false;

    public void setDbSyncEnabled(boolean dbSyncEnabled) {
        this.dbSyncEnabled = dbSyncEnabled;
    }

    public boolean isDbSyncEnabled() {
        return dbSyncEnabled;
    }

    // --- Application Operations ---

    public synchronized void save(Application app) {
        if (app == null) return;
        putApplicationInMemory(app);
        IdGenerator.syncFromExistingId(app.getApplicationId());
        if (dbSyncEnabled) {
            upsertApplicationInDb(app);
        }
    }

    private void putApplicationInMemory(Application app) {
        applicationById.put(app.getApplicationId(), app);
        studentDriveCompositeKeys.add(app.getStudentId() + "#" + app.getDriveId());
    }

    public boolean upsertApplicationInDb(Application app) {
        String sql = "INSERT INTO applications (application_id, student_id, student_roll_number, student_name, "
                + "drive_id, company_name, job_role, applied_date, status, remarks, sample_record) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE status = VALUES(status), remarks = VALUES(remarks)";
        try (Connection conn = DBConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, app.getApplicationId());
            ps.setString(2, app.getStudentId());
            ps.setString(3, app.getStudentRollNumber());
            ps.setString(4, app.getStudentName());
            ps.setString(5, app.getDriveId());
            ps.setString(6, app.getCompanyName());
            ps.setString(7, app.getJobRole());
            ps.setString(8, app.getAppliedDate());
            ps.setString(9, app.getStatus().name());
            ps.setString(10, app.getRemarks());
            ps.setBoolean(11, app.isSampleRecord());
            return ps.executeUpdate() > 0;
        } catch (ClassNotFoundException | SQLException e) {
            System.err.println("  [DB Warning] Could not persist application " + app.getApplicationId() + ": " + e.getMessage());
            return false;
        }
    }

    public List<Application> findAllFromDatabase() {
        if (!dbSyncEnabled) {
            return findAll();
        }
        List<Application> list = new ArrayList<>();
        String sql = "SELECT * FROM applications ORDER BY application_id";
        try (Connection conn = DBConnectionManager.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                list.add(mapRowToApplication(rs));
            }
        } catch (ClassNotFoundException | SQLException e) {
            System.err.println("  [DB Warning] Error reading applications from MySQL: " + e.getMessage());
            return findAll();
        }
        return list;
    }

    public List<Application> findApplicationsByStudentFromDatabase(String studentId) {
        if (!dbSyncEnabled) {
            return findByStudentId(studentId);
        }
        List<Application> list = new ArrayList<>();
        String sql = "SELECT * FROM applications WHERE student_id = ? ORDER BY application_id";
        try (Connection conn = DBConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRowToApplication(rs));
                }
            }
        } catch (ClassNotFoundException | SQLException e) {
            System.err.println("  [DB Warning] Error reading student application history: " + e.getMessage());
            return findByStudentId(studentId);
        }
        return list;
    }

    public synchronized void loadFromDatabase() {
        String appSql = "SELECT * FROM applications ORDER BY application_id";
        String intSql = "SELECT * FROM interviews ORDER BY interview_id";
        String resSql = "SELECT * FROM placement_results ORDER BY result_id";
        try (Connection conn = DBConnectionManager.getConnection();
             Statement stmt = conn.createStatement()) {

            applicationById.clear();
            studentDriveCompositeKeys.clear();
            try (ResultSet rs = stmt.executeQuery(appSql)) {
                while (rs.next()) {
                    Application app = mapRowToApplication(rs);
                    putApplicationInMemory(app);
                    IdGenerator.syncFromExistingId(app.getApplicationId());
                }
            }

            interviewById.clear();
            try (ResultSet rs = stmt.executeQuery(intSql)) {
                while (rs.next()) {
                    Interview interview = mapRowToInterview(rs);
                    interviewById.put(interview.getInterviewId(), interview);
                    IdGenerator.syncFromExistingId(interview.getInterviewId());
                }
            }

            resultById.clear();
            resultByStudentId.clear();
            try (ResultSet rs = stmt.executeQuery(resSql)) {
                while (rs.next()) {
                    PlacementResult result = mapRowToResult(rs);
                    resultById.put(result.getResultId(), result);
                    resultByStudentId.put(result.getStudentId(), result);
                    IdGenerator.syncFromExistingId(result.getResultId());
                }
            }
        } catch (ClassNotFoundException | SQLException e) {
            System.err.println("  [DB Warning] Failed loading recruitment records: " + e.getMessage());
        }
    }

    private Application mapRowToApplication(ResultSet rs) throws SQLException {
        Application app = new Application(
                rs.getString("application_id"),
                rs.getString("student_id"),
                rs.getString("student_roll_number"),
                rs.getString("student_name"),
                rs.getString("drive_id"),
                rs.getString("company_name"),
                rs.getString("job_role"),
                rs.getString("applied_date"),
                rs.getBoolean("sample_record")
        );
        try {
            app.setStatus(ApplicationStatus.valueOf(rs.getString("status")));
        } catch (IllegalArgumentException ignored) {
            app.setStatus(ApplicationStatus.SUBMITTED);
        }
        app.setRemarks(rs.getString("remarks"));
        return app;
    }

    private Interview mapRowToInterview(ResultSet rs) throws SQLException {
        Interview interview = new Interview(
                rs.getString("interview_id"),
                rs.getString("application_id"),
                rs.getInt("round_number"),
                rs.getString("round_name"),
                rs.getString("scheduled_date_time"),
                rs.getString("interview_mode")
        );
        try {
            interview.setStatus(InterviewStatus.valueOf(rs.getString("status")));
        } catch (IllegalArgumentException ignored) {
            interview.setStatus(InterviewStatus.SCHEDULED);
        }
        interview.setInterviewerFeedback(rs.getString("interviewer_feedback"));
        return interview;
    }

    private PlacementResult mapRowToResult(ResultSet rs) throws SQLException {
        return new PlacementResult(
                rs.getString("result_id"),
                rs.getString("student_id"),
                rs.getString("student_roll_number"),
                rs.getString("student_name"),
                rs.getString("company_id"),
                rs.getString("company_name"),
                rs.getString("drive_id"),
                rs.getString("job_role"),
                rs.getDouble("offered_ctc_lpa"),
                rs.getString("offer_date"),
                rs.getString("offer_letter_reference")
        );
    }

    public synchronized void removeByStudentId(String studentId) {
        if (studentId == null) return;
        List<String> toRemove = new ArrayList<>();
        for (Application app : applicationById.values()) {
            if (studentId.equalsIgnoreCase(app.getStudentId())) {
                toRemove.add(app.getApplicationId());
                studentDriveCompositeKeys.remove(app.getStudentId() + "#" + app.getDriveId());
            }
        }
        for (String id : toRemove) {
            applicationById.remove(id);
            interviewById.entrySet().removeIf(e -> id.equalsIgnoreCase(e.getValue().getApplicationId()));
        }
    }

    public synchronized boolean existsByStudentAndDrive(String studentId, String driveId) {
        if (studentId == null || driveId == null) return false;
        return studentDriveCompositeKeys.contains(studentId + "#" + driveId);
    }

    public synchronized Optional<Application> findById(String applicationId) {
        if (applicationId == null) return Optional.empty();
        return Optional.ofNullable(applicationById.get(applicationId));
    }

    public synchronized List<Application> findByStudentId(String studentId) {
        if (studentId == null) return Collections.emptyList();
        List<Application> list = new ArrayList<>();
        for (Application app : applicationById.values()) {
            if (studentId.equalsIgnoreCase(app.getStudentId())) {
                list.add(app);
            }
        }
        return list;
    }

    public synchronized List<Application> findByDriveId(String driveId) {
        if (driveId == null) return Collections.emptyList();
        List<Application> list = new ArrayList<>();
        for (Application app : applicationById.values()) {
            if (driveId.equalsIgnoreCase(app.getDriveId())) {
                list.add(app);
            }
        }
        return list;
    }

    public synchronized List<Application> findAll() {
        return new ArrayList<>(applicationById.values());
    }

    public synchronized List<Application> findPendingApplications() {
        List<Application> pending = new ArrayList<>();
        for (Application app : applicationById.values()) {
            if (app.getStatus() == ApplicationStatus.SUBMITTED || app.getStatus() == ApplicationStatus.UNDER_REVIEW) {
                pending.add(app);
            }
        }
        return pending;
    }

    // --- Interview Round Operations ---

    public synchronized void saveInterview(Interview interview) {
        if (interview == null) return;
        interviewById.put(interview.getInterviewId(), interview);
        IdGenerator.syncFromExistingId(interview.getInterviewId());
        if (dbSyncEnabled) {
            String sql = "INSERT INTO interviews (interview_id, application_id, round_number, round_name, "
                    + "scheduled_date_time, interview_mode, status, interviewer_feedback) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) "
                    + "ON DUPLICATE KEY UPDATE status = VALUES(status), interviewer_feedback = VALUES(interviewer_feedback)";
            try (Connection conn = DBConnectionManager.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, interview.getInterviewId());
                ps.setString(2, interview.getApplicationId());
                ps.setInt(3, interview.getRoundNumber());
                ps.setString(4, interview.getRoundName());
                ps.setString(5, interview.getScheduledDateTime());
                ps.setString(6, interview.getInterviewMode());
                ps.setString(7, interview.getStatus().name());
                ps.setString(8, interview.getInterviewerFeedback());
                ps.executeUpdate();
            } catch (ClassNotFoundException | SQLException e) {
                System.err.println("  [DB Warning] Could not persist interview: " + e.getMessage());
            }
        }
    }

    public synchronized Optional<Interview> findInterviewById(String interviewId) {
        if (interviewId == null) return Optional.empty();
        return Optional.ofNullable(interviewById.get(interviewId));
    }

    public synchronized List<Interview> findInterviewsByApplicationId(String applicationId) {
        if (applicationId == null) return Collections.emptyList();
        List<Interview> rounds = new ArrayList<>();
        for (Interview i : interviewById.values()) {
            if (applicationId.equalsIgnoreCase(i.getApplicationId())) {
                rounds.add(i);
            }
        }
        return rounds;
    }

    public synchronized List<Interview> findAllInterviews() {
        return new ArrayList<>(interviewById.values());
    }

    // --- Placement Result & Offer Operations ---

    public synchronized void saveResult(PlacementResult result) {
        if (result == null) return;
        resultById.put(result.getResultId(), result);
        resultByStudentId.put(result.getStudentId(), result);
        IdGenerator.syncFromExistingId(result.getResultId());
        if (dbSyncEnabled) {
            String sql = "INSERT INTO placement_results (result_id, student_id, student_roll_number, student_name, "
                    + "company_id, company_name, drive_id, job_role, offered_ctc_lpa, offer_date, offer_letter_reference) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                    + "ON DUPLICATE KEY UPDATE offered_ctc_lpa = VALUES(offered_ctc_lpa)";
            try (Connection conn = DBConnectionManager.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, result.getResultId());
                ps.setString(2, result.getStudentId());
                ps.setString(3, result.getStudentRollNumber());
                ps.setString(4, result.getStudentName());
                ps.setString(5, result.getCompanyId());
                ps.setString(6, result.getCompanyName());
                ps.setString(7, result.getDriveId());
                ps.setString(8, result.getJobRole());
                ps.setDouble(9, result.getOfferedCtcLpa());
                ps.setString(10, result.getOfferDate());
                ps.setString(11, result.getOfferLetterReference());
                ps.executeUpdate();
            } catch (ClassNotFoundException | SQLException e) {
                System.err.println("  [DB Warning] Could not persist placement result: " + e.getMessage());
            }
        }
    }

    public synchronized Optional<PlacementResult> findResultById(String resultId) {
        if (resultId == null) return Optional.empty();
        return Optional.ofNullable(resultById.get(resultId));
    }

    public synchronized Optional<PlacementResult> findResultByStudentId(String studentId) {
        if (studentId == null) return Optional.empty();
        return Optional.ofNullable(resultByStudentId.get(studentId));
    }

    public synchronized List<PlacementResult> findAllResults() {
        return new ArrayList<>(resultById.values());
    }

    public synchronized double calculateAverageCtc() {
        if (resultById.isEmpty()) return 0.0;
        double total = 0.0;
        for (PlacementResult r : resultById.values()) {
            total += r.getOfferedCtcLpa();
        }
        return total / resultById.size();
    }
}
