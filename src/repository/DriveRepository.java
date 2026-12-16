package repository;

import database.DBConnectionManager;
import model.Company;
import model.EligibilityCriteria;
import model.PlacementDrive;
import model.enums.DriveStatus;
import utils.IdGenerator;

import java.sql.*;
import java.util.*;

/**
 * Unified repository managing Company recruiter profiles and Placement Drives,
 * backed by in-memory Maps and MySQL JDBC CRUD (PreparedStatement, Statement, ResultSet).
 */
public class DriveRepository {

    private final Map<String, Company> companyById = new LinkedHashMap<>();
    private final Map<String, Company> companyByEmail = new HashMap<>();
    private final Map<String, PlacementDrive> driveById = new LinkedHashMap<>();
    private boolean dbSyncEnabled = false;

    public void setDbSyncEnabled(boolean dbSyncEnabled) {
        this.dbSyncEnabled = dbSyncEnabled;
    }

    public boolean isDbSyncEnabled() {
        return dbSyncEnabled;
    }

    // --- Company Operations ---

    public synchronized void saveCompany(Company company) {
        if (company == null) return;
        putCompanyInMemory(company);
        IdGenerator.syncFromExistingId(company.getUserId());
        if (dbSyncEnabled) {
            upsertCompanyInDb(company);
        }
    }

    private void putCompanyInMemory(Company company) {
        companyById.put(company.getUserId(), company);
        if (company.getEmail() != null) {
            companyByEmail.put(company.getEmail().toLowerCase(), company);
        }
    }

    public boolean upsertCompanyInDb(Company company) {
        String sql = "INSERT INTO companies (user_id, company_name, email, password, phone_number, "
                + "industry_domain, website_url, hr_contact_person, sample_record) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE company_name = VALUES(company_name), email = VALUES(email), "
                + "phone_number = VALUES(phone_number), industry_domain = VALUES(industry_domain), "
                + "website_url = VALUES(website_url), hr_contact_person = VALUES(hr_contact_person)";
        try (Connection conn = DBConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, company.getUserId());
            ps.setString(2, company.getCompanyName());
            ps.setString(3, company.getEmail());
            ps.setString(4, company.getPassword());
            ps.setString(5, company.getPhoneNumber());
            ps.setString(6, company.getIndustryDomain());
            ps.setString(7, company.getWebsiteUrl());
            ps.setString(8, company.getHrContactPerson());
            ps.setBoolean(9, company.isSampleRecord());
            return ps.executeUpdate() > 0;
        } catch (ClassNotFoundException | SQLException e) {
            System.err.println("  [DB Warning] Could not persist company " + company.getUserId() + ": " + e.getMessage());
            return false;
        }
    }

    public synchronized boolean deleteCompanyById(String companyId) {
        if (companyId == null) return false;
        Company removed = companyById.remove(companyId);
        if (removed != null && removed.getEmail() != null) {
            companyByEmail.remove(removed.getEmail().toLowerCase());
        }
        // Remove associated drives in memory
        driveById.entrySet().removeIf(entry -> companyId.equalsIgnoreCase(entry.getValue().getCompanyId()));

        if (dbSyncEnabled) {
            String sql = "DELETE FROM companies WHERE user_id = ?";
            try (Connection conn = DBConnectionManager.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, companyId);
                return ps.executeUpdate() > 0 || removed != null;
            } catch (ClassNotFoundException | SQLException e) {
                System.err.println("  [DB Warning] Failed deleting company from DB: " + e.getMessage());
            }
        }
        return removed != null;
    }

    public synchronized Optional<Company> findCompanyById(String companyId) {
        if (companyId == null) return Optional.empty();
        return Optional.ofNullable(companyById.get(companyId));
    }

    public List<Company> findAllCompaniesFromDatabase() {
        if (!dbSyncEnabled) {
            return findAllCompanies();
        }
        List<Company> list = new ArrayList<>();
        String sql = "SELECT * FROM companies ORDER BY user_id";
        try (Connection conn = DBConnectionManager.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                list.add(mapRowToCompany(rs));
            }
        } catch (ClassNotFoundException | SQLException e) {
            System.err.println("  [DB Warning] Error reading companies from MySQL: " + e.getMessage());
            return findAllCompanies();
        }
        return list;
    }

    public synchronized Optional<Company> findCompanyByEmail(String email) {
        if (email == null) return Optional.empty();
        return Optional.ofNullable(companyByEmail.get(email.toLowerCase()));
    }

    public synchronized boolean existsCompanyByEmail(String email) {
        if (email == null) return false;
        return companyByEmail.containsKey(email.toLowerCase());
    }

    public synchronized List<Company> findAllCompanies() {
        return new ArrayList<>(companyById.values());
    }

    public int countCompaniesInDatabase() {
        String sql = "SELECT COUNT(*) FROM companies";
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

    // --- Placement Drive Operations ---

    public synchronized void saveDrive(PlacementDrive drive) {
        if (drive == null) return;
        driveById.put(drive.getDriveId(), drive);
        IdGenerator.syncFromExistingId(drive.getDriveId());
        if (dbSyncEnabled) {
            upsertDriveInDb(drive);
        }
    }

    public boolean upsertDriveInDb(PlacementDrive drive) {
        String sql = "INSERT INTO placement_drives (drive_id, company_id, company_name, job_role, job_description, "
                + "package_ctc_lpa, job_location, min_cgpa, min_tenth_percentage, min_twelfth_percentage, "
                + "max_allowed_backlogs, allowed_branches, graduation_batch_year, application_deadline, status, sample_record) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE job_role = VALUES(job_role), job_description = VALUES(job_description), "
                + "package_ctc_lpa = VALUES(package_ctc_lpa), job_location = VALUES(job_location), "
                + "min_cgpa = VALUES(min_cgpa), status = VALUES(status)";

        EligibilityCriteria c = drive.getCriteria();
        double minCgpa = c != null ? c.getMinCgpa() : 0.0;
        double min10th = c != null ? c.getMinTenthPercentage() : 0.0;
        double min12th = c != null ? c.getMinTwelfthPercentage() : 0.0;
        int maxBacklogs = c != null ? c.getMaxAllowedActiveBacklogs() : 0;
        String branches = c != null ? String.join(",", c.getAllowedBranches()) : "";
        int batchYear = c != null ? c.getGraduationBatchYear() : 0;

        try (Connection conn = DBConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, drive.getDriveId());
            ps.setString(2, drive.getCompanyId());
            ps.setString(3, drive.getCompanyName());
            ps.setString(4, drive.getJobRole());
            ps.setString(5, drive.getJobDescription());
            ps.setDouble(6, drive.getPackageCtcLpa());
            ps.setString(7, drive.getJobLocation());
            ps.setDouble(8, minCgpa);
            ps.setDouble(9, min10th);
            ps.setDouble(10, min12th);
            ps.setInt(11, maxBacklogs);
            ps.setString(12, branches);
            ps.setInt(13, batchYear);
            ps.setString(14, drive.getApplicationDeadline());
            ps.setString(15, drive.getStatus().name());
            ps.setBoolean(16, drive.isSampleRecord());
            return ps.executeUpdate() > 0;
        } catch (ClassNotFoundException | SQLException e) {
            System.err.println("  [DB Warning] Could not persist drive " + drive.getDriveId() + ": " + e.getMessage());
            return false;
        }
    }

    public synchronized void loadFromDatabase() {
        String compSql = "SELECT * FROM companies ORDER BY user_id";
        String driveSql = "SELECT * FROM placement_drives ORDER BY drive_id";
        try (Connection conn = DBConnectionManager.getConnection();
             Statement stmt = conn.createStatement()) {

            companyById.clear();
            companyByEmail.clear();
            try (ResultSet rs = stmt.executeQuery(compSql)) {
                while (rs.next()) {
                    Company c = mapRowToCompany(rs);
                    putCompanyInMemory(c);
                    IdGenerator.syncFromExistingId(c.getUserId());
                }
            }

            driveById.clear();
            try (ResultSet rs = stmt.executeQuery(driveSql)) {
                while (rs.next()) {
                    PlacementDrive d = mapRowToDrive(rs);
                    driveById.put(d.getDriveId(), d);
                    IdGenerator.syncFromExistingId(d.getDriveId());
                }
            }
        } catch (ClassNotFoundException | SQLException e) {
            System.err.println("  [DB Warning] Failed loading companies/drives: " + e.getMessage());
        }
    }

    private Company mapRowToCompany(ResultSet rs) throws SQLException {
        return new Company(
                rs.getString("user_id"),
                rs.getString("company_name"),
                rs.getString("email"),
                rs.getString("password"),
                rs.getString("phone_number"),
                rs.getString("industry_domain"),
                rs.getString("website_url"),
                rs.getString("hr_contact_person"),
                rs.getBoolean("sample_record")
        );
    }

    private PlacementDrive mapRowToDrive(ResultSet rs) throws SQLException {
        String branchesStr = rs.getString("allowed_branches");
        Set<String> branches = new LinkedHashSet<>();
        if (branchesStr != null && !branchesStr.trim().isEmpty()) {
            for (String b : branchesStr.split(",")) {
                if (!b.trim().isEmpty()) branches.add(b.trim().toUpperCase());
            }
        }
        EligibilityCriteria criteria = new EligibilityCriteria(
                rs.getDouble("min_cgpa"),
                rs.getDouble("min_tenth_percentage"),
                rs.getDouble("min_twelfth_percentage"),
                rs.getInt("max_allowed_backlogs"),
                branches,
                rs.getInt("graduation_batch_year")
        );
        PlacementDrive drive = new PlacementDrive(
                rs.getString("drive_id"),
                rs.getString("company_id"),
                rs.getString("company_name"),
                rs.getString("job_role"),
                rs.getString("job_description"),
                rs.getDouble("package_ctc_lpa"),
                rs.getString("job_location"),
                criteria,
                rs.getString("application_deadline"),
                rs.getBoolean("sample_record")
        );
        try {
            drive.setStatus(DriveStatus.valueOf(rs.getString("status")));
        } catch (IllegalArgumentException ignored) {
            drive.setStatus(DriveStatus.OPEN);
        }
        return drive;
    }

    public synchronized Optional<PlacementDrive> findDriveById(String driveId) {
        if (driveId == null) return Optional.empty();
        return Optional.ofNullable(driveById.get(driveId));
    }

    public synchronized List<PlacementDrive> findAllDrives() {
        return new ArrayList<>(driveById.values());
    }

    public synchronized List<PlacementDrive> findOpenDrives() {
        List<PlacementDrive> openDrives = new ArrayList<>();
        for (PlacementDrive d : driveById.values()) {
            if (d.isOpen()) {
                openDrives.add(d);
            }
        }
        return openDrives;
    }

    public synchronized List<PlacementDrive> findDrivesByCompanyId(String companyId) {
        if (companyId == null) return Collections.emptyList();
        List<PlacementDrive> companyDrives = new ArrayList<>();
        for (PlacementDrive d : driveById.values()) {
            if (companyId.equalsIgnoreCase(d.getCompanyId())) {
                companyDrives.add(d);
            }
        }
        return companyDrives;
    }
}
