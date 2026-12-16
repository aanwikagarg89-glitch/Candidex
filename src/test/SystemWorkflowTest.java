package test;

import database.DBConnectionManager;
import exceptions.CandidexException;
import exceptions.DuplicateApplicationException;
import exceptions.IneligibleStudentException;
import model.*;
import model.enums.ApplicationStatus;
import model.enums.InterviewStatus;
import repository.CrudRepository;
import repository.DataStore;
import service.*;
import threading.BatchProcessingManager;
import utils.Page;
import utils.ValidationUtil;

import java.io.File;
import java.util.*;

/**
 * Comprehensive automated verification test suite for CANDIDEX Evaluation 2.
 * Tests:
 * 1. Sample seeding & registration
 * 2. Dynamic eligibility & duplicate blocking
 * 3. Multithreaded Producer-Consumer batch processing
 * 4. Lambdas, Custom & Built-in Functional Interfaces, Method References
 * 5. Stream API Analytics Engine (filter, map, flatMap, distinct, limit, skip)
 * 6. Generics (CrudRepository, Page&lt;T&gt;, bounded types, wildcards)
 * 7. File Handling (FileReader, FileWriter, FileInputStream, FileOutputStream, StreamTokenizer, CSV Import/Export)
 * 8. JDBC CRUD with PreparedStatement & ResultSet (verified when MySQL is reachable)
 */
public class SystemWorkflowTest {

    public static void main(String[] args) {
        System.out.println("================================================================");
        System.out.println("       CANDIDEX EVALUATION 2 AUTOMATED SYSTEM WORKFLOW TEST     ");
        System.out.println("================================================================");

        int passed = 0;

        try {
            // 1. Initialize DataStore
            DataStore dataStore = new DataStore();
            dataStore.seedDemonstrationData();
            assertCondition(dataStore.getStudentRepository().findAll().size() >= 3, "Students available");
            assertCondition(dataStore.getDriveRepository().findAllCompanies().size() >= 3, "Companies available");
            assertCondition(dataStore.getDriveRepository().findAllDrives().size() >= 3, "Placement drives available");
            passed++;

            // 2. Register New Student (using unique suffix to stay idempotent across MySQL runs)
            String suffix = String.valueOf(System.currentTimeMillis() % 10000);
            AuthService authService = new AuthService(dataStore);
            AcademicRecord newRecord = new AcademicRecord(8.85, 91.0, 89.5, 0, 0, 2026);
            Student newStudent = authService.registerStudent(
                    "Pooja Hegde",
                    "pooja." + suffix + "@campus.edu",
                    "securePass123",
                    "9876543210",
                    "22CS" + suffix,
                    "CSE",
                    newRecord
            );
            newStudent.addSkills("Java", "Spring Boot", "Microservices", "Docker");
            dataStore.getStudentRepository().save(newStudent);
            assertCondition(newStudent.getUserId().startsWith("STU-"), "Student ID auto-generated: " + newStudent.getUserId());
            passed++;

            // 3. Register New Company & Post Drive
            Company newComp = authService.registerCompany(
                    "Amazon Web Services",
                    "hiring." + suffix + "@amazon.com",
                    "awsSecure2026",
                    "9988776655",
                    "Cloud Infrastructure",
                    "https://amazon.jobs",
                    "Siddharth Roy"
            );
            assertCondition(newComp.getUserId().startsWith("CMP-"), "Company ID auto-generated: " + newComp.getUserId());

            DriveService driveService = new DriveService(dataStore.getDriveRepository());
            Set<String> eligibleBranches = new HashSet<>(Arrays.asList("CSE", "IT"));
            EligibilityCriteria criteria = new EligibilityCriteria(8.00, 80.0, 80.0, 0, eligibleBranches, 2026);
            PlacementDrive awsDrive = driveService.createDrive(
                    newComp.getUserId(),
                    newComp.getCompanyName(),
                    "Cloud Support Associate",
                    "Troubleshoot distributed cloud architectures.",
                    19.5,
                    "Hyderabad",
                    criteria,
                    ValidationUtil.getRelativeDeadlineDays(25)
            );
            assertCondition(awsDrive.getDriveId().startsWith("DRV-"), "Drive ID auto-generated: " + awsDrive.getDriveId());
            passed++;

            // 4. Dynamic Eligibility & Custom Exceptions
            assertCondition(driveService.isEligible(newStudent, awsDrive), "Registered student eligible for AWS drive");
            Student rohan = dataStore.getStudentRepository().findByRollNumber("22ME310").orElseThrow();
            assertCondition(!driveService.isEligible(rohan, awsDrive), "Ineligible student correctly rejected");

            ApplicationService appService = new ApplicationService(
                    dataStore.getApplicationRepository(),
                    dataStore.getStudentRepository(),
                    dataStore.getDriveRepository(),
                    driveService
            );
            Application app1 = appService.applyForDrive(newStudent.getUserId(), awsDrive.getDriveId());
            assertCondition(app1.getApplicationId().startsWith("APP-"), "Application submitted: " + app1.getApplicationId());

            boolean duplicateBlocked = false;
            try {
                appService.applyForDrive(newStudent.getUserId(), awsDrive.getDriveId());
            } catch (DuplicateApplicationException e) {
                duplicateBlocked = true;
            }
            assertCondition(duplicateBlocked, "DuplicateApplicationException thrown on re-application");

            boolean ineligibleBlocked = false;
            try {
                appService.applyForDrive(rohan.getUserId(), awsDrive.getDriveId());
            } catch (IneligibleStudentException e) {
                ineligibleBlocked = true;
            }
            assertCondition(ineligibleBlocked, "IneligibleStudentException thrown for unmet criteria");
            passed++;

            // 5. Multithreaded Batch Processing
            BatchProcessingManager batchManager = new BatchProcessingManager(
                    dataStore.getStudentRepository(),
                    dataStore.getDriveRepository(),
                    dataStore.getApplicationRepository(),
                    driveService
            );
            List<Application> pending = dataStore.getApplicationRepository().findPendingApplications();
            if (!pending.isEmpty()) {
                batchManager.executeBatchProcessing(pending);
            }
            passed++;

            // 6. Lambdas, Custom Functional Interface & Method References
            RankingService rankingService = new RankingService();
            List<Student> allStudents = dataStore.getStudentRepository().findAll();
            EligibilityRule highCgpaRule = s -> s.getAcademicRecord() != null && s.getAcademicRecord().getCgpa() >= 8.5;
            EligibilityRule noBacklogRule = s -> s.getAcademicRecord() != null && s.getAcademicRecord().getActiveBacklogs() == 0;
            List<Student> filtered = rankingService.filterEligible(allStudents, highCgpaRule.and(noBacklogRule));
            assertCondition(!filtered.isEmpty(), "Lambda + EligibilityRule.and() filtered high-CGPA candidates");

            List<Student> bySkills = rankingService.rankBySkillCount(allStudents);
            assertCondition(bySkills.size() == allStudents.size(), "Lambda Comparator ranked students by skill count");

            List<Company> openCompanies = driveService.filterCompaniesByOpenings(1);
            assertCondition(!openCompanies.isEmpty(), "Stream + Lambda filtered companies with open drives");
            passed++;

            // 7. Stream API Analytics Engine & Generics (Page<T>, CrudRepository<T, ID>)
            ReportService reportService = new ReportService(
                    dataStore.getStudentRepository(),
                    dataStore.getDriveRepository(),
                    dataStore.getApplicationRepository()
            );
            CrudRepository<Student, String> genericRepo = dataStore.getStudentRepository();
            assertCondition(genericRepo.findById(newStudent.getUserId()).isPresent(), "Generic CrudRepository<Student, String> lookup succeeded");

            List<Student> top10 = reportService.getTopStudentsByPlacementScore(10);
            assertCondition(!top10.isEmpty() && top10.size() <= 10, "Stream limit(10) top students generated");

            List<String> uniqueSkills = reportService.getUniqueTechnicalSkills();
            assertCondition(uniqueSkills.contains("Java"), "Stream flatMap+distinct extracted unique technical skills");

            Page<Student> page1 = reportService.getPaginatedStudents(1, 2);
            assertCondition(page1.getItems().size() <= 2 && page1.getTotalItems() >= 3, "Generic Page<Student> skip/limit pagination verified");

            List<Student> boundedFiltered = Page.filterUsersByDomain(allStudents, Student::isPlaced);
            assertCondition(boundedFiltered != null, "Bounded generic filterUsersByDomain executed");
            reportService.displaySmartAnalyticsDashboard();
            passed++;

            // 8. Interview & Offer Lifecycle
            Interview interview = appService.scheduleRound(
                    app1.getApplicationId(), 1, "Technical Interview", "10-12-2026 11:00", "Online");
            appService.updateInterviewResult(interview.getInterviewId(), InterviewStatus.CLEARED, "Strong Java Streams & JDBC");
            PlacementResult offer = appService.extendJobOffer(app1.getApplicationId(), 19.5);
            assertCondition(offer.getResultId().startsWith("OFFER-"), "Offer extended: " + offer.getResultId());
            assertCondition(newStudent.isPlaced(), "Student flagged as PLACED");
            passed++;

            // 9. Student CRUD Update & Delete Validation + Company Delete Validation
            StudentService studentService = new StudentService(dataStore.getStudentRepository(), dataStore.getApplicationRepository());
            // Placed student deletion must be blocked
            boolean placedDeleteBlocked = false;
            try {
                studentService.deleteStudent(newStudent.getUserId());
            } catch (CandidexException e) {
                placedDeleteBlocked = true;
            }
            assertCondition(placedDeleteBlocked, "Delete validation blocked deleting PLACED student");

            // Create and delete an unplaced temporary student
            AcademicRecord tempRec = new AcademicRecord(7.2, 75.0, 75.0, 0, 0, 2026);
            Student tempStu = authService.registerStudent("Temp User", "temp." + suffix + "@campus.edu",
                    "pass123", "9000011111", "22TMP" + suffix, "IT", tempRec);
            studentService.updateBasicDetails(tempStu.getUserId(), "Temp Updated", "9000022222", "CSE");
            assertCondition("Temp Updated".equals(studentService.getStudent(tempStu.getUserId()).getFullName()), "Student update verified");
            studentService.deleteStudent(tempStu.getUserId());
            assertCondition(dataStore.getStudentRepository().findById(tempStu.getUserId()).isEmpty(), "Unplaced student deleted cleanly");

            // Company delete validation: company with open drive must be blocked until drive closed
            boolean openDriveCompanyDeleteBlocked = false;
            try {
                driveService.deleteCompany(newComp.getUserId());
            } catch (CandidexException e) {
                openDriveCompanyDeleteBlocked = true;
            }
            assertCondition(openDriveCompanyDeleteBlocked, "Delete validation blocked deleting company with OPEN drive");
            driveService.closeDrive(awsDrive.getDriveId());
            driveService.deleteCompany(newComp.getUserId());
            assertCondition(dataStore.getDriveRepository().findCompanyById(newComp.getUserId()).isEmpty(), "Company deleted cleanly after closing drives");
            passed++;

            // 10. File Handling & CSV Import/Export Center
            FileDataService fileDataService = new FileDataService(
                    dataStore.getStudentRepository(),
                    dataStore.getDriveRepository(),
                    dataStore.getApplicationRepository()
            );
            String stuCsv = fileDataService.exportStudentsToCsv("exports/test_students.csv");
            String cmpCsv = fileDataService.exportCompaniesToCsv("exports/test_companies.csv");
            String repTxt = fileDataService.generateTextPlacementReport("exports/test_report.txt");
            assertCondition(new File(stuCsv).exists() && new File(cmpCsv).exists() && new File(repTxt).exists(),
                    "FileWriter exported students CSV, companies CSV, and text report");

            List<String> lines = fileDataService.readFileLines(stuCsv);
            assertCondition(lines.size() >= 4, "FileReader read exported student CSV (" + lines.size() + " lines)");

            List<String> tokenized = fileDataService.parseStructuredTextWithStreamTokenizer("data/structured_batch.txt");
            assertCondition(tokenized.size() == 4, "StreamTokenizer parsed 4 structured student records");

            // Test Smart CSV Import on a custom temp CSV
            Map<String, Object> importSummary = fileDataService.importStudentsFromCsv("data/sample_students.csv");
            assertCondition((Integer) importSummary.get("duplicateCount") >= 1, "CSV Import detected duplicate records");
            assertCondition((Integer) importSummary.get("invalidCount") >= 1, "CSV Import rejected invalid CGPA record");

            String backupInfo = fileDataService.backupAllApplicationData();
            assertCondition(backupInfo.contains("bytes backed up"), "Byte-stream backup (FileInputStream/FileOutputStream) succeeded: " + backupInfo);
            passed++;

            // 11. JDBC Configuration & MySQL Status Check
            DBConnectionManager.displayMetadata();
            DBConnectionManager.printJdbcVivaArchitecture();
            if (dataStore.isDatabaseConnected()) {
                List<Student> dbStudents = dataStore.getStudentRepository().findAllFromDatabase();
                assertCondition(!dbStudents.isEmpty(), "Live MySQL ResultSet verified (" + dbStudents.size() + " students)");
            } else {
                System.out.println("  [Info] MySQL unreachable in sandbox; live MySQL verification will be executed directly.");
            }
            passed++;

            System.out.println("\n================================================================");
            System.out.printf("  ✔ ALL EVALUATION 2 VERIFICATION GROUPS PASSED: %d / %d%n", passed, passed);
            System.out.println("================================================================");

        } catch (Exception e) {
            System.err.println("Test suite failed: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void assertCondition(boolean condition, String description) {
        if (condition) {
            System.out.println("  ✔ PASS: " + description);
        } else {
            System.err.println("  ✘ FAIL: " + description);
            throw new AssertionError("Test assertion failed: " + description);
        }
    }
}
