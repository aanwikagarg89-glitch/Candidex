package repository;

import database.DBConnectionManager;
import exceptions.InvalidAcademicDataException;
import model.AcademicRecord;
import model.Student;
import utils.IdGenerator;

import java.sql.*;
import java.util.*;

/**
 * Repository for Student entities backed by both in-memory Maps
 * and MySQL JDBC CRUD operations (PreparedStatement, Statement, ResultSet).
 * Implements the generic CrudRepository&lt;Student, String&gt; contract.
 */
public class StudentRepository implements CrudRepository<Student, String> {

    private final Map<String, Student> studentById = new LinkedHashMap<>();
    private final Map<String, Student> studentByRoll = new HashMap<>();
    private final Map<String, Student> studentByEmail = new HashMap<>();
    private boolean dbSyncEnabled = false;

    public void setDbSyncEnabled(boolean dbSyncEnabled) {
        this.dbSyncEnabled = dbSyncEnabled;
    }

    public boolean isDbSyncEnabled() {
        return dbSyncEnabled;
    }

    @Override
    public synchronized void save(Student student) {
        if (student == null) return;
        putInMemory(student);
        IdGenerator.syncFromExistingId(student.getUserId());
        if (dbSyncEnabled) {
            upsertStudentInDb(student);
        }
    }

    private void putInMemory(Student student) {
        studentById.put(student.getUserId(), student);
        if (student.getRollNumber() != null) {
            studentByRoll.put(student.getRollNumber().toUpperCase(), student);
        }
        if (student.getEmail() != null) {
            studentByEmail.put(student.getEmail().toLowerCase(), student);
        }
    }

    /**
     * Persists or updates a Student in MySQL using PreparedStatement (SQL injection safe).
     */
    public boolean upsertStudentInDb(Student student) {
        String sql = "INSERT INTO students (user_id, full_name, email, password, phone_number, roll_number, "
                + "department, cgpa, tenth_percentage, twelfth_percentage, active_backlogs, "
                + "total_history_backlogs, graduation_year, skills, placed, sample_record) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE full_name = VALUES(full_name), email = VALUES(email), "
                + "phone_number = VALUES(phone_number), department = VALUES(department), "
                + "cgpa = VALUES(cgpa), tenth_percentage = VALUES(tenth_percentage), "
                + "twelfth_percentage = VALUES(twelfth_percentage), active_backlogs = VALUES(active_backlogs), "
                + "total_history_backlogs = VALUES(total_history_backlogs), graduation_year = VALUES(graduation_year), "
                + "skills = VALUES(skills), placed = VALUES(placed)";

        AcademicRecord rec = student.getAcademicRecord();
        double cgpa = rec != null ? rec.getCgpa() : 0.0;
        double tenth = rec != null ? rec.getTenthPercentage() : 0.0;
        double twelfth = rec != null ? rec.getTwelfthPercentage() : 0.0;
        int activeBacklogs = rec != null ? rec.getActiveBacklogs() : 0;
        int historyBacklogs = rec != null ? rec.getTotalHistoryBacklogs() : 0;
        int gradYear = rec != null ? rec.getGraduationYear() : 2026;
        String skillsStr = String.join(",", student.getSkills());

        try (Connection conn = DBConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, student.getUserId());
            ps.setString(2, student.getFullName());
            ps.setString(3, student.getEmail());
            ps.setString(4, student.getPassword());
            ps.setString(5, student.getPhoneNumber());
            ps.setString(6, student.getRollNumber());
            ps.setString(7, student.getDepartment());
            ps.setDouble(8, cgpa);
            ps.setDouble(9, tenth);
            ps.setDouble(10, twelfth);
            ps.setInt(11, activeBacklogs);
            ps.setInt(12, historyBacklogs);
            ps.setInt(13, gradYear);
            ps.setString(14, skillsStr);
            ps.setBoolean(15, student.isPlaced());
            ps.setBoolean(16, student.isSampleRecord());
            return ps.executeUpdate() > 0;
        } catch (ClassNotFoundException | SQLException e) {
            System.err.println("  [DB Warning] Could not persist student " + student.getUserId() + ": " + e.getMessage());
            return false;
        }
    }

    /**
     * Loads all student rows from MySQL using Statement + ResultSet and refreshes memory.
     */
    public synchronized int loadFromDatabase() {
        String sql = "SELECT * FROM students ORDER BY user_id";
        int loaded = 0;
        try (Connection conn = DBConnectionManager.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            studentById.clear();
            studentByRoll.clear();
            studentByEmail.clear();
            while (rs.next()) {
                Student s = mapRowToStudent(rs);
                putInMemory(s);
                IdGenerator.syncFromExistingId(s.getUserId());
                loaded++;
            }
        } catch (ClassNotFoundException | SQLException | InvalidAcademicDataException e) {
            System.err.println("  [DB Warning] Failed loading students: " + e.getMessage());
        }
        return loaded;
    }

    /**
     * Direct JDBC search by Student ID using PreparedStatement and ResultSet.
     */
    public Optional<Student> findByIdFromDatabase(String userId) {
        if (!dbSyncEnabled) {
            return findById(userId);
        }
        String sql = "SELECT * FROM students WHERE user_id = ?";
        try (Connection conn = DBConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Student s = mapRowToStudent(rs);
                    putInMemory(s);
                    return Optional.of(s);
                }
            }
        } catch (ClassNotFoundException | SQLException | InvalidAcademicDataException e) {
            System.err.println("  [DB Warning] Error querying student by ID: " + e.getMessage());
        }
        return Optional.empty();
    }

    /**
     * Direct JDBC read of all students using Statement and ResultSet typed getters.
     */
    public List<Student> findAllFromDatabase() {
        if (!dbSyncEnabled) {
            return findAll();
        }
        List<Student> list = new ArrayList<>();
        String sql = "SELECT * FROM students ORDER BY user_id";
        try (Connection conn = DBConnectionManager.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                list.add(mapRowToStudent(rs));
            }
        } catch (ClassNotFoundException | SQLException | InvalidAcademicDataException e) {
            System.err.println("  [DB Warning] Error reading students from MySQL: " + e.getMessage());
            return findAll();
        }
        return list;
    }

    public int countInDatabase() {
        String sql = "SELECT COUNT(*) FROM students";
        try (Connection conn = DBConnectionManager.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            if (rs.next()) {
                return rs.getInt(1);
            }
        } catch (ClassNotFoundException | SQLException ignored) {
            // Fall through
        }
        return -1;
    }

    private Student mapRowToStudent(ResultSet rs) throws SQLException, InvalidAcademicDataException {
        String userId = rs.getString("user_id");
        String fullName = rs.getString("full_name");
        String email = rs.getString("email");
        String password = rs.getString("password");
        String phone = rs.getString("phone_number");
        String roll = rs.getString("roll_number");
        String dept = rs.getString("department");
        double cgpa = rs.getDouble("cgpa");
        double tenth = rs.getDouble("tenth_percentage");
        double twelfth = rs.getDouble("twelfth_percentage");
        int activeBacklogs = rs.getInt("active_backlogs");
        int historyBacklogs = rs.getInt("total_history_backlogs");
        int gradYear = rs.getInt("graduation_year");
        String skillsStr = rs.getString("skills");
        boolean placed = rs.getBoolean("placed");
        boolean sample = rs.getBoolean("sample_record");

        AcademicRecord record = new AcademicRecord(cgpa, tenth, twelfth, activeBacklogs, historyBacklogs, gradYear);
        Student student = new Student(userId, fullName, email, password, phone, roll, dept, record, sample);
        student.setPlaced(placed);
        if (skillsStr != null && !skillsStr.trim().isEmpty()) {
            student.addSkills(skillsStr.split(","));
        }
        return student;
    }

    @Override
    public synchronized Optional<Student> findById(String userId) {
        if (userId == null) return Optional.empty();
        return Optional.ofNullable(studentById.get(userId));
    }

    public synchronized Optional<Student> findByRollNumber(String rollNumber) {
        if (rollNumber == null) return Optional.empty();
        return Optional.ofNullable(studentByRoll.get(rollNumber.toUpperCase()));
    }

    public synchronized Optional<Student> findByEmail(String email) {
        if (email == null) return Optional.empty();
        return Optional.ofNullable(studentByEmail.get(email.toLowerCase()));
    }

    public synchronized boolean existsByRollNumber(String rollNumber) {
        if (rollNumber == null) return false;
        return studentByRoll.containsKey(rollNumber.toUpperCase());
    }

    public synchronized boolean existsByEmail(String email) {
        if (email == null) return false;
        return studentByEmail.containsKey(email.toLowerCase());
    }

    @Override
    public synchronized List<Student> findAll() {
        return new ArrayList<>(studentById.values());
    }

    @Override
    public synchronized boolean deleteById(String userId) {
        if (userId == null) return false;
        Student removed = studentById.remove(userId);
        if (removed != null) {
            if (removed.getRollNumber() != null) {
                studentByRoll.remove(removed.getRollNumber().toUpperCase());
            }
            if (removed.getEmail() != null) {
                studentByEmail.remove(removed.getEmail().toLowerCase());
            }
        }
        if (dbSyncEnabled) {
            String sql = "DELETE FROM students WHERE user_id = ?";
            try (Connection conn = DBConnectionManager.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, userId);
                return ps.executeUpdate() > 0 || removed != null;
            } catch (ClassNotFoundException | SQLException e) {
                System.err.println("  [DB Warning] Failed deleting student from DB: " + e.getMessage());
            }
        }
        return removed != null;
    }

    public synchronized List<Student> findByDepartment(String dept) {
        if (dept == null) return Collections.emptyList();
        List<Student> result = new ArrayList<>();
        for (Student s : studentById.values()) {
            if (dept.equalsIgnoreCase(s.getDepartment())) {
                result.add(s);
            }
        }
        return result;
    }

    public synchronized List<Student> findUnplaced() {
        List<Student> result = new ArrayList<>();
        for (Student s : studentById.values()) {
            if (!s.isPlaced()) {
                result.add(s);
            }
        }
        return result;
    }

    public synchronized List<Student> findPlaced() {
        List<Student> result = new ArrayList<>();
        for (Student s : studentById.values()) {
            if (s.isPlaced()) {
                result.add(s);
            }
        }
        return result;
    }
}
