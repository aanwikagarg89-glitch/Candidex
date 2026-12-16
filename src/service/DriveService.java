package service;

import exceptions.CandidexException;
import model.AcademicRecord;
import model.Company;
import model.EligibilityCriteria;
import model.PlacementDrive;
import model.Student;
import repository.DriveRepository;
import utils.IdGenerator;
import utils.ValidationUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Consolidated service orchestrating Recruiting Company CRUD, Placement Drive lifecycles,
 * Lambda-based filtering, and the dynamic eligibility rule engine.
 */
public class DriveService {

    private final DriveRepository driveRepository;

    public DriveService(DriveRepository driveRepository) {
        this.driveRepository = driveRepository;
    }

    // --- Company Profile CRUD Operations ---

    public Company getCompany(String companyId) throws CandidexException {
        return driveRepository.findCompanyById(companyId)
                .orElseThrow(() -> new CandidexException("Company [" + companyId + "] not found."));
    }

    public List<Company> getAllCompanies() {
        return driveRepository.isDbSyncEnabled()
                ? driveRepository.findAllCompaniesFromDatabase()
                : driveRepository.findAllCompanies();
    }

    public void updateCompanyProfile(String companyId, String industry, String website, String hrContact, String phone)
            throws CandidexException {
        Company company = getCompany(companyId);
        if (ValidationUtil.isNotEmpty(industry)) {
            company.setIndustryDomain(industry.trim());
        }
        if (ValidationUtil.isNotEmpty(website)) {
            company.setWebsiteUrl(website.trim());
        }
        if (ValidationUtil.isNotEmpty(hrContact)) {
            company.setHrContactPerson(hrContact.trim());
        }
        if (ValidationUtil.isNotEmpty(phone)) {
            if (!ValidationUtil.isValidPhone(phone)) {
                throw new CandidexException("Invalid phone number format.");
            }
            company.setPhoneNumber(phone.trim());
        }
        driveRepository.saveCompany(company);
    }

    /**
     * Deletes a company only if it currently has no OPEN placement drives.
     */
    public void deleteCompany(String companyId) throws CandidexException {
        Company company = getCompany(companyId);
        boolean hasOpenDrives = getDrivesByCompany(company.getUserId()).stream()
                .anyMatch(PlacementDrive::isOpen);
        if (hasOpenDrives) {
            throw new CandidexException("Deletion blocked: Company [" + company.getCompanyName()
                    + "] still has active OPEN placement drives. Close them first.");
        }
        boolean deleted = driveRepository.deleteCompanyById(companyId);
        if (!deleted) {
            throw new CandidexException("Failed to delete company [" + companyId + "].");
        }
    }

    /**
     * Filters companies having at least `minOpenings` active open drives using Streams and Lambdas.
     */
    public List<Company> filterCompaniesByOpenings(int minOpenings) {
        return driveRepository.findAllCompanies().stream()
                .filter(c -> countOpenDrivesForCompany(c.getUserId()) >= minOpenings)
                .collect(Collectors.toList());
    }

    public long countOpenDrivesForCompany(String companyId) {
        return driveRepository.findDrivesByCompanyId(companyId).stream()
                .filter(PlacementDrive::isOpen)
                .count();
    }

    // --- Placement Drive Operations ---

    public PlacementDrive createDrive(String companyId, String companyName, String jobRole, String description,
                                      double packageCtcLpa, String location, EligibilityCriteria criteria,
                                      String deadlineDate) {
        String driveId = IdGenerator.generateDriveId();
        PlacementDrive drive = new PlacementDrive(driveId, companyId, companyName, jobRole, description,
                packageCtcLpa, location, criteria, deadlineDate, false);
        driveRepository.saveDrive(drive);
        return drive;
    }

    public List<PlacementDrive> getOpenDrives() {
        return driveRepository.findOpenDrives();
    }

    public List<PlacementDrive> getAllDrives() {
        return driveRepository.findAllDrives();
    }

    public List<PlacementDrive> getDrivesByCompany(String companyId) {
        return driveRepository.findDrivesByCompanyId(companyId);
    }

    public PlacementDrive getDrive(String driveId) throws CandidexException {
        return driveRepository.findDriveById(driveId)
                .orElseThrow(() -> new CandidexException("Placement Drive [" + driveId + "] not found."));
    }

    public void closeDrive(String driveId) throws CandidexException {
        PlacementDrive drive = getDrive(driveId);
        drive.closeDrive();
        driveRepository.saveDrive(drive);
    }

    // --- Dynamic Eligibility Engine & Custom Functional Interface Support ---

    /**
     * Filters students using the custom @FunctionalInterface EligibilityRule.
     */
    public List<Student> filterStudentsByCustomRule(List<Student> students, EligibilityRule rule) {
        if (students == null || rule == null) {
            return Collections.emptyList();
        }
        return students.stream()
                .filter(rule::test)
                .collect(Collectors.toList());
    }

    public boolean isEligible(Student student, PlacementDrive drive) {
        if (student == null || drive == null) {
            return false;
        }
        return getEligibilityDiagnosticReasons(student, drive).isEmpty();
    }

    public List<String> getEligibilityDiagnosticReasons(Student student, PlacementDrive drive) {
        if (student == null || drive == null) {
            return Collections.singletonList("Invalid student or drive reference.");
        }

        EligibilityCriteria criteria = drive.getCriteria();
        if (criteria == null) {
            return Collections.emptyList();
        }

        AcademicRecord record = student.getAcademicRecord();
        if (record == null) {
            return Collections.singletonList("Student academic record is incomplete or missing.");
        }

        List<String> failures = new ArrayList<>();

        if (record.getCgpa() < criteria.getMinCgpa()) {
            failures.add(String.format("CGPA shortfall: Student CGPA (%.2f) is below required minimum (%.2f).",
                    record.getCgpa(), criteria.getMinCgpa()));
        }
        if (record.getTenthPercentage() < criteria.getMinTenthPercentage()) {
            failures.add(String.format("10th marks shortfall: Student percentage (%.1f%%) < Required (%.1f%%).",
                    record.getTenthPercentage(), criteria.getMinTenthPercentage()));
        }
        if (record.getTwelfthPercentage() < criteria.getMinTwelfthPercentage()) {
            failures.add(String.format("12th marks shortfall: Student percentage (%.1f%%) < Required (%.1f%%).",
                    record.getTwelfthPercentage(), criteria.getMinTwelfthPercentage()));
        }
        if (record.getActiveBacklogs() > criteria.getMaxAllowedActiveBacklogs()) {
            failures.add(String.format("Backlog restriction: Student has %d active backlogs (Max permitted: %d).",
                    record.getActiveBacklogs(), criteria.getMaxAllowedActiveBacklogs()));
        }
        if (!criteria.isBranchAllowed(student.getDepartment())) {
            failures.add(String.format("Branch restriction: Student branch [%s] is not in permitted branches %s.",
                    student.getDepartment(), criteria.getAllowedBranches()));
        }
        if (criteria.getGraduationBatchYear() > 0 && record.getGraduationYear() != criteria.getGraduationBatchYear()) {
            failures.add(String.format("Graduation batch mismatch: Expected batch %d, but student is from %d.",
                    criteria.getGraduationBatchYear(), record.getGraduationYear()));
        }

        return failures;
    }
}
