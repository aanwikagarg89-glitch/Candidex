package app;

import database.DBConnectionManager;
import exceptions.*;
import model.*;
import model.enums.ApplicationStatus;
import model.enums.InterviewStatus;
import repository.*;
import service.*;
import threading.BatchProcessingManager;
import utils.Page;
import utils.StudentPlacementScoreComparator;
import utils.ValidationUtil;

import java.io.IOException;
import java.util.*;

/**
 * Interactive Command-Line Interface (CLI) Menu System for CANDIDEX.
 * Implements role-specific navigation for Guest, Student, Administrator, and Company users.
 */
public class ConsoleMenu {

    private final DataStore dataStore;
    private final SessionManager sessionManager;
    private final AuthService authService;
    private final StudentService studentService;
    private final DriveService driveService;
    private final ApplicationService applicationService;
    private final RankingService rankingService;
    private final ReportService reportService;
    private final FileDataService fileDataService;
    private final BatchProcessingManager batchProcessingManager;

    public ConsoleMenu(DataStore dataStore, SessionManager sessionManager) {
        this.dataStore = dataStore;
        this.sessionManager = sessionManager;
        this.authService = new AuthService(dataStore);
        this.studentService = new StudentService(dataStore.getStudentRepository(), dataStore.getApplicationRepository());
        this.driveService = new DriveService(dataStore.getDriveRepository());
        this.applicationService = new ApplicationService(
                dataStore.getApplicationRepository(),
                dataStore.getStudentRepository(),
                dataStore.getDriveRepository(),
                this.driveService);
        this.rankingService = new RankingService();
        this.reportService = new ReportService(
                dataStore.getStudentRepository(),
                dataStore.getDriveRepository(),
                dataStore.getApplicationRepository());
        this.fileDataService = new FileDataService(
                dataStore.getStudentRepository(),
                dataStore.getDriveRepository(),
                dataStore.getApplicationRepository());
        this.batchProcessingManager = new BatchProcessingManager(
                dataStore.getStudentRepository(),
                dataStore.getDriveRepository(),
                dataStore.getApplicationRepository(),
                this.driveService);
    }

    public void start() {
        boolean exitProgram = false;
        while (!exitProgram) {
            if (!sessionManager.isAuthenticated()) {
                exitProgram = handleGuestMenu();
            } else {
                User user = sessionManager.getCurrentUser();
                switch (user.getRole()) {
                    case STUDENT:
                        handleStudentMenu((Student) user);
                        break;
                    case ADMIN:
                        handleAdminMenu((Admin) user);
                        break;
                    case COMPANY:
                        handleCompanyMenu((Company) user);
                        break;
                }
            }
        }
        System.out.println("\nThank you for using CANDIDEX. Program terminated cleanly.");
    }

    // =========================================================================
    // GUEST / AUTHENTICATION MENU
    // =========================================================================

    private boolean handleGuestMenu() {
        printHeader("CANDIDEX: CAMPUS PLACEMENT MANAGEMENT SYSTEM");
        System.out.printf("  Database Mode: %s%n",
                dataStore.isDatabaseConnected() ? "MySQL Connected (candidex_db)" : "In-Memory Fallback Mode");
        System.out.println("----------------------------------------------------------------");
        System.out.println("1. Login (Student / Admin / Company)");
        System.out.println("2. Student Registration (Enter profile, academics & skills)");
        System.out.println("3. Company Registration (Onboard corporate recruiter)");
        System.out.println("4. Browse Active Placement Drives");
        System.out.println("5. Exit");
        System.out.println("----------------------------------------------------------------");

        int choice = InputHelper.readInt("Select an option", 1, 5);
        switch (choice) {
            case 1:
                loginUser();
                break;
            case 2:
                registerStudentInteractive();
                break;
            case 3:
                registerCompanyInteractive();
                break;
            case 4:
                browseActiveDrivesGuest();
                break;
            case 5:
                return true;
        }
        return false;
    }

    private void loginUser() {
        printHeader("USER LOGIN");
        System.out.println("Hint for Viva Demo:");
        System.out.println("  • Admin   : admin@campus.edu / admin123");
        System.out.println("  • Student : rahul.sharma@campus.edu / pass123");
        System.out.println("  • Company : careers@google.com / comp123");
        System.out.println("----------------------------------------------------------------");

        String email = InputHelper.readEmail("Enter Registered Email");
        String password = InputHelper.readString("Enter Password", false);

        Optional<User> userOpt = authService.authenticate(email, password);
        if (userOpt.isPresent()) {
            User user = userOpt.get();
            sessionManager.createSession(user);
            System.out.printf("%n✔ Authentication successful! Welcome, %s [%s]%n",
                    user.getFullName(), user.getRole().getDisplayName());
        } else {
            System.out.println("\n✘ Invalid email or password. Please check your credentials.");
        }
    }

    private void registerStudentInteractive() {
        printHeader("STUDENT REGISTRATION");
        System.out.println("Please provide your accurate academic credentials.");
        System.out.println("----------------------------------------------------------------");

        String fullName = InputHelper.readString("Full Name", false);
        String email = InputHelper.readEmail("Email Address");
        String password = InputHelper.readString("Create Password (min 4 characters)", false);
        String phone = InputHelper.readPhone("Contact Phone Number");
        String rollNumber = InputHelper.readString("University Roll Number", false);
        String department = InputHelper.readString("Department / Branch (e.g. CSE, ECE, MECH, IT)", false);

        System.out.println("\n--- Academic Information ---");
        double cgpa = InputHelper.readDouble("Current Cumulative CGPA", 0.0, 10.0);
        double tenth = InputHelper.readDouble("10th Standard Percentage", 0.0, 100.0);
        double twelfth = InputHelper.readDouble("12th / Diploma Percentage", 0.0, 100.0);
        int activeBacklogs = InputHelper.readInt("Active / Standing Backlogs", 0, 20);
        int historyBacklogs = InputHelper.readInt("Total Historical Backlogs", activeBacklogs, 30);
        int gradYear = InputHelper.readInt("Expected Graduation Batch Year", 2024, 2030);
        Set<String> skills = InputHelper.readCommaSeparatedSet("Skills Inventory");

        try {
            AcademicRecord academicRecord = new AcademicRecord(cgpa, tenth, twelfth, activeBacklogs, historyBacklogs, gradYear);
            Student newStudent = authService.registerStudent(fullName, email, password, phone, rollNumber, department, academicRecord);
            for (String skill : skills) {
                newStudent.addSkill(skill);
            }
            dataStore.getStudentRepository().save(newStudent);

            System.out.println("\n✔ Registration successful! Student profile created.");
            System.out.printf("  Assigned Student ID: %s%n", newStudent.getUserId());
        } catch (CandidexException e) {
            System.err.printf("%n✘ Registration Failed: %s%n", e.getMessage());
        }
    }

    private void registerCompanyInteractive() {
        printHeader("COMPANY RECRUITER REGISTRATION");
        String companyName = InputHelper.readString("Company Name", false);
        String email = InputHelper.readEmail("Official Company Email");
        String password = InputHelper.readString("Account Password", false);
        String phone = InputHelper.readPhone("Contact Phone Number");
        String industry = InputHelper.readString("Industry Sector (e.g. Cloud, FinTech, E-Commerce)", false);
        String website = InputHelper.readString("Careers / Corporate Website", false);
        String hrName = InputHelper.readString("HR Lead / Recruiter Full Name", false);

        try {
            Company newCompany = authService.registerCompany(companyName, email, password, phone, industry, website, hrName);
            System.out.println("\n✔ Company registered successfully!");
            System.out.printf("  Assigned Company ID: %s%n", newCompany.getUserId());
        } catch (CandidexException e) {
            System.err.printf("%n✘ Registration Failed: %s%n", e.getMessage());
        }
    }

    private void browseActiveDrivesGuest() {
        printHeader("CURRENTLY ACTIVE PLACEMENT DRIVES");
        List<PlacementDrive> openDrives = driveService.getOpenDrives();
        if (openDrives.isEmpty()) {
            System.out.println("No open placement drives at this time.");
            return;
        }
        openDrives.forEach(PlacementDrive::displayDriveSummary);
    }

    // =========================================================================
    // STUDENT ROLE MENU
    // =========================================================================

    private void handleStudentMenu(Student student) {
        printHeader("STUDENT DASHBOARD — " + student.getFullName().toUpperCase());
        System.out.println("1. View My Profile & Academic Record");
        System.out.println("2. Edit Profile & Academic Details");
        System.out.println("3. Manage Skills (Add / Remove)");
        System.out.println("4. Browse Placement Drives & Check Live Eligibility");
        System.out.println("5. Apply for a Placement Drive");
        System.out.println("6. View My Submitted Applications & Status History");
        System.out.println("7. View Scheduled Interview Rounds");
        System.out.println("8. View Placement Result / Offer Letter");
        System.out.println("9. Logout");
        System.out.println("----------------------------------------------------------------");

        int choice = InputHelper.readInt("Select an option", 1, 9);
        switch (choice) {
            case 1:
                student.displayProfile();
                break;
            case 2:
                editStudentProfile(student);
                break;
            case 3:
                manageStudentSkills(student);
                break;
            case 4:
                browseDrivesWithEligibility(student);
                break;
            case 5:
                applyForDriveInteractive(student);
                break;
            case 6:
                viewStudentApplications(student);
                break;
            case 7:
                viewStudentInterviews(student);
                break;
            case 8:
                viewStudentPlacementResult(student);
                break;
            case 9:
                sessionManager.destroySession();
                System.out.println("\n✔ Logged out successfully.");
                break;
        }
    }

    private void editStudentProfile(Student student) {
        printHeader("EDIT STUDENT PROFILE");
        System.out.println("1. Edit Full Name");
        System.out.println("2. Edit Phone Number");
        System.out.println("3. Edit Department / Branch");
        System.out.println("4. Update Academic Details");
        System.out.println("5. Back to Dashboard");
        System.out.println("----------------------------------------------------------------");
        int choice = InputHelper.readInt("Select an option", 1, 5);
        try {
            switch (choice) {
                case 1:
                    String name = InputHelper.readString("Enter New Full Name", false);
                    studentService.updateBasicDetails(student.getUserId(), name, student.getPhoneNumber(), student.getDepartment());
                    System.out.println("✔ Name updated successfully!");
                    break;
                case 2:
                    String phone = InputHelper.readPhone("Enter New Phone Number");
                    studentService.updateBasicDetails(student.getUserId(), student.getFullName(), phone, student.getDepartment());
                    System.out.println("✔ Phone number updated successfully!");
                    break;
                case 3:
                    String department = InputHelper.readString("Enter New Department", false);
                    studentService.updateBasicDetails(student.getUserId(), student.getFullName(), student.getPhoneNumber(), department);
                    System.out.println("✔ Department updated successfully!");
                    break;
                case 4:
                    updateStudentAcademics(student);
                    break;
                case 5:
                    break;
            }
        } catch (CandidexException e) {
            System.out.println("✘ Profile update failed: " + e.getMessage());
        }
    }

    private void updateStudentAcademics(Student student) {
        printHeader("UPDATE ACADEMIC RECORD");
        try {
            double cgpa = InputHelper.readDouble("Current Cumulative CGPA", 0.0, 10.0);
            double tenth = InputHelper.readDouble("10th Standard Percentage", 0.0, 100.0);
            double twelfth = InputHelper.readDouble("12th / Diploma Percentage", 0.0, 100.0);
            int active = InputHelper.readInt("Active Backlogs Count", 0, 20);
            int history = InputHelper.readInt("Total Historical Backlogs", active, 30);
            int year = InputHelper.readInt("Graduation Batch Year", 2024, 2030);

            studentService.updateAcademicRecord(student.getUserId(), cgpa, tenth, twelfth, active, history, year);
            System.out.println("\n✔ Academic record updated successfully!");
        } catch (CandidexException e) {
            System.err.printf("%n✘ Update failed: %s%n", e.getMessage());
        }
    }

    private void manageStudentSkills(Student student) {
        printHeader("MANAGE SKILLS INVENTORY");
        System.out.printf("Current Skills: %s%n",
                student.getSkills().isEmpty() ? "[None]" : String.join(", ", student.getSkills()));
        System.out.println("1. Add Skill Tag");
        System.out.println("2. Remove Skill Tag");
        System.out.println("3. Back to Dashboard");

        int choice = InputHelper.readInt("Select an option", 1, 3);
        try {
            if (choice == 1) {
                String skill = InputHelper.readString("Enter skill name (e.g. Java, AWS, React)", false);
                studentService.addSkill(student.getUserId(), skill);
                System.out.println("✔ Skill added!");
            } else if (choice == 2) {
                String skill = InputHelper.readString("Enter skill name to remove", false);
                boolean removed = studentService.removeSkill(student.getUserId(), skill);
                System.out.println(removed ? "✔ Skill removed." : "✘ Skill was not found in your inventory.");
            }
        } catch (CandidexException e) {
            System.err.println(e.getMessage());
        }
    }

    private void browseDrivesWithEligibility(Student student) {
        printHeader("PLACEMENT DRIVES & DYNAMIC ELIGIBILITY EVALUATION");
        List<PlacementDrive> openDrives = driveService.getOpenDrives();
        if (openDrives.isEmpty()) {
            System.out.println("No open placement drives found.");
            return;
        }

        System.out.println("Evaluating your eligibility against all active company drives...\n");
        for (PlacementDrive drive : openDrives) {
            drive.displayDriveSummary();
            List<String> diagnosticReasons = driveService.getEligibilityDiagnosticReasons(student, drive);
            if (diagnosticReasons.isEmpty()) {
                System.out.println(">>> ELIGIBILITY STATUS: [✔ FULLY ELIGIBLE TO APPLY]");
            } else {
                System.out.println(">>> ELIGIBILITY STATUS: [✘ INELIGIBLE]");
                System.out.println("    Unmet Criteria:");
                diagnosticReasons.forEach(reason -> System.out.println("    - " + reason));
            }
            System.out.println("----------------------------------------------------------------");
        }
    }

    private void applyForDriveInteractive(Student student) {
        printHeader("APPLY FOR PLACEMENT DRIVE");
        String driveId = InputHelper.readString("Enter Drive ID to apply (e.g. DRV-1000)", false).toUpperCase();

        try {
            Application app = applicationService.applyForDrive(student.getUserId(), driveId);
            System.out.println("\n✔ APPLICATION SUBMITTED SUCCESSFULLY!");
            System.out.printf("  Application Reference ID: %s%n", app.getApplicationId());
            System.out.printf("  Applied For             : %s at %s%n", app.getJobRole(), app.getCompanyName());
            System.out.printf("  Status                  : %s%n", app.getStatus().getDescription());
        } catch (DuplicateApplicationException e) {
            System.err.printf("%n✘ Duplicate Application: You have already applied for this placement drive.%n");
        } catch (IneligibleStudentException e) {
            System.err.printf("%n✘ Application Rejected by Eligibility Engine:%n");
            e.getFailureReasons().forEach(reason -> System.err.println("  • " + reason));
        } catch (CandidexException e) {
            System.err.printf("%n✘ Application Error: %s%n", e.getMessage());
        }
    }

    private void viewStudentApplications(Student student) {
        printHeader("MY SUBMITTED APPLICATIONS & HISTORY");
        List<Application> apps = applicationService.getApplicationHistoryForStudent(student.getUserId());
        if (apps.isEmpty()) {
            System.out.println("You have not submitted any placement applications yet.");
            return;
        }
        apps.forEach(Application::displaySummary);
    }

    private void viewStudentInterviews(Student student) {
        printHeader("SCHEDULED INTERVIEW ROUNDS");
        List<Application> apps = applicationService.getStudentApplications(student.getUserId());
        boolean hasInterviews = false;
        for (Application a : apps) {
            List<Interview> rounds = applicationService.getInterviewsForApplication(a.getApplicationId());
            if (!rounds.isEmpty()) {
                hasInterviews = true;
                System.out.printf("Company: %s | Role: %s (Application: %s)%n",
                        a.getCompanyName(), a.getJobRole(), a.getApplicationId());
                for (Interview i : rounds) {
                    System.out.print("  ↳ ");
                    i.displayInterviewCard();
                }
                System.out.println();
            }
        }
        if (!hasInterviews) {
            System.out.println("No interview rounds scheduled yet.");
        }
    }

    private void viewStudentPlacementResult(Student student) {
        printHeader("FINAL PLACEMENT RESULTS & OFFERS");
        Optional<PlacementResult> offerOpt = dataStore.getApplicationRepository()
                .findResultByStudentId(student.getUserId());
        if (offerOpt.isPresent()) {
            offerOpt.get().displayOffer();
        } else {
            System.out.println("No final placement offers extended yet. Keep preparing and applying!");
        }
    }

    // =========================================================================
    // ADMINISTRATOR / TPO CONTROL CENTER (8 STRUCTURED MODULES)
    // =========================================================================

    private void handleAdminMenu(Admin admin) {
        printHeader("ADMINISTRATOR (TPO) CONTROL CENTER — " + admin.getFullName().toUpperCase());
        System.out.printf("  Persistence: %s%n",
                dataStore.isDatabaseConnected() ? "MySQL Active (candidex_db)" : "In-Memory Mode");
        System.out.println("----------------------------------------------------------------");
        System.out.println("1. Student Management (Add, View, Search, Update, Delete)");
        System.out.println("2. Company Management (Companies & Placement Drives)");
        System.out.println("3. Placement Applications");
        System.out.println("4. Placement Analytics");
        System.out.println("5. Advanced Student Ranking");
        System.out.println("6. Data Import/Export");
        System.out.println("7. Logout");
        System.out.println("----------------------------------------------------------------");

        int choice = InputHelper.readInt("Select module", 1, 7);
        switch (choice) {
            case 1:
                adminStudentManagementMenu();
                break;
            case 2:
                adminCompanyManagementMenu();
                break;
            case 3:
                adminApplicationManagementMenu();
                break;
            case 4:
                analyticsEngineMenu();
                break;
            case 5:
                advancedRankingMenu(studentService.getAllStudents());
                break;
            case 6:
                dataImportExportCenterMenu();
                break;
            case 7:
                sessionManager.destroySession();
                System.out.println("\n✔ Admin logged out successfully.");
                break;
        }
    }

    // --- Module 1: Student Management (Full CRUD) ---
    private void adminStudentManagementMenu() {
        printHeader("1. STUDENT MANAGEMENT");
        System.out.println("1. View All Students (Formatted Directory)");
        System.out.println("2. Search Student by ID / Roll Number");
        System.out.println("3. Filter Students by Department / Unplaced");
        System.out.println("4. Add New Student");
        System.out.println("5. Update Student Details & Academics");
        System.out.println("6. Delete Student (with Validation)");
        System.out.println("7. Back to Admin Menu");
        System.out.println("----------------------------------------------------------------");

        int opt = InputHelper.readInt("Select an option", 1, 7);
        switch (opt) {
            case 1:
                printStudentTable(studentService.getAllStudents());
                break;
            case 2:
                String query = InputHelper.readString("Enter Student ID (STU-xxxx) or Roll Number", false);
                Optional<Student> byId = dataStore.getStudentRepository().isDbSyncEnabled()
                        ? dataStore.getStudentRepository().findByIdFromDatabase(query.toUpperCase())
                        : dataStore.getStudentRepository().findById(query.toUpperCase());
                Optional<Student> match = byId.isPresent()
                        ? byId
                        : dataStore.getStudentRepository().findByRollNumber(query);
                if (match.isPresent()) {
                    match.get().displayProfile();
                } else {
                    System.out.println("✘ No student found for: " + query);
                }
                break;
            case 3:
                System.out.println("  1) By Department   2) Unplaced Only   3) Placed Only");
                int sub = InputHelper.readInt("Filter", 1, 3);
                if (sub == 1) {
                    String dept = InputHelper.readString("Enter Department (e.g. CSE, ECE)", false);
                    printStudentTable(dataStore.getStudentRepository().findByDepartment(dept));
                } else if (sub == 2) {
                    printStudentTable(dataStore.getStudentRepository().findUnplaced());
                } else {
                    printStudentTable(dataStore.getStudentRepository().findPlaced());
                }
                break;
            case 4:
                registerStudentInteractive();
                break;
            case 5:
                String updId = InputHelper.readString("Enter Student ID to update (e.g. STU-1000)", false).toUpperCase();
                try {
                    Student target = studentService.getStudent(updId);
                    editStudentProfile(target);
                } catch (CandidexException e) {
                    System.err.println("✘ " + e.getMessage());
                }
                break;
            case 6:
                String delId = InputHelper.readString("Enter Student ID to delete", false).toUpperCase();
                try {
                    Student target = studentService.getStudent(delId);
                    if (InputHelper.readBoolean("Confirm delete student " + target.getFullName() + " (" + delId + ")?")) {
                        studentService.deleteStudent(delId);
                        System.out.println("✔ Student deleted successfully.");
                    }
                } catch (CandidexException e) {
                    System.err.println("✘ " + e.getMessage());
                }
                break;
            case 7:
                break;
        }
    }

    // --- Module 2: Company Management (Full CRUD + Drives) ---
    private void adminCompanyManagementMenu() {
        printHeader("2. COMPANY & DRIVE MANAGEMENT");
        System.out.println("1. View All Registered Companies");
        System.out.println("2. Filter Companies by Job Openings (Lambda / Stream)");
        System.out.println("3. Add / Register New Company");
        System.out.println("4. Update Company Information");
        System.out.println("5. Delete Company (where permitted)");
        System.out.println("6. View All Placement Drives");
        System.out.println("7. Create Placement Drive");
        System.out.println("8. Close a Placement Drive");
        System.out.println("9. Back to Admin Menu");
        System.out.println("----------------------------------------------------------------");

        int opt = InputHelper.readInt("Select an option", 1, 9);
        switch (opt) {
            case 1:
                List<Company> companies = driveService.getAllCompanies();
                if (companies.isEmpty()) System.out.println("No companies registered.");
                else companies.forEach(Company::displayProfile);
                break;
            case 2:
                int minOpen = InputHelper.readInt("Minimum number of active open drives", 1, 10);
                List<Company> filtered = driveService.filterCompaniesByOpenings(minOpen);
                Page.printUserSummaryList(filtered, "Companies with >= " + minOpen + " Open Drives");
                break;
            case 3:
                registerCompanyInteractive();
                break;
            case 4:
                String cmpId = InputHelper.readString("Enter Company ID to update (e.g. CMP-1000)", false).toUpperCase();
                try {
                    Company c = driveService.getCompany(cmpId);
                    updateCompanyProfile(c);
                } catch (CandidexException e) {
                    System.err.println("✘ " + e.getMessage());
                }
                break;
            case 5:
                String delCmpId = InputHelper.readString("Enter Company ID to delete", false).toUpperCase();
                try {
                    driveService.deleteCompany(delCmpId);
                    System.out.println("✔ Company deleted successfully.");
                } catch (CandidexException e) {
                    System.err.println("✘ " + e.getMessage());
                }
                break;
            case 6:
                List<PlacementDrive> drives = driveService.getAllDrives();
                if (drives.isEmpty()) System.out.println("No drives posted.");
                else drives.forEach(PlacementDrive::displayDriveSummary);
                break;
            case 7:
                adminCreateDrive();
                break;
            case 8:
                adminCloseDrive();
                break;
            case 9:
                break;
        }
    }

    // --- Module 3: Placement Applications ---
    private void adminApplicationManagementMenu() {
        printHeader("3. PLACEMENT APPLICATIONS MANAGEMENT");
        System.out.println("1. View All Submitted Applications");
        System.out.println("2. View Application History for a Student");
        System.out.println("3. Update Application Status");
        System.out.println("4. Run Multithreaded Application Verification (Worker Threads)");
        System.out.println("5. Back to Admin Menu");
        System.out.println("----------------------------------------------------------------");

        int opt = InputHelper.readInt("Select an option", 1, 5);
        switch (opt) {
            case 1:
                List<Application> all = applicationService.getAllApplications();
                if (all.isEmpty()) System.out.println("No applications submitted yet.");
                else all.forEach(Application::displaySummary);
                break;
            case 2:
                String stuId = InputHelper.readString("Enter Student ID (e.g. STU-1000)", false).toUpperCase();
                List<Application> history = applicationService.getApplicationHistoryForStudent(stuId);
                if (history.isEmpty()) System.out.println("No application history found for " + stuId);
                else history.forEach(Application::displaySummary);
                break;
            case 3:
                String appId = InputHelper.readString("Enter Application ID (e.g. APP-1000)", false).toUpperCase();
                System.out.println("Select New Status: 1. UNDER_REVIEW | 2. SHORTLISTED | 3. INTERVIEW_SCHEDULED | 4. REJECTED | 5. SELECTED");
                int st = InputHelper.readInt("Status choice", 1, 5);
                ApplicationStatus[] statuses = {
                        ApplicationStatus.UNDER_REVIEW, ApplicationStatus.SHORTLISTED,
                        ApplicationStatus.INTERVIEW_SCHEDULED, ApplicationStatus.REJECTED, ApplicationStatus.SELECTED
                };
                String remarks = InputHelper.readString("Remarks", false);
                try {
                    applicationService.updateStatus(appId, statuses[st - 1], remarks);
                    System.out.println("✔ Application status updated!");
                } catch (CandidexException e) {
                    System.err.println("✘ " + e.getMessage());
                }
                break;
            case 4:
                adminRunBatchProcessing();
                break;
            case 5:
                break;
        }
    }

    // --- Module 4: CANDIDEX PLACEMENT ANALYTICS ENGINE (Stream API) ---
    private void analyticsEngineMenu() {
        printHeader("4. CANDIDEX PLACEMENT ANALYTICS ENGINE (JAVA STREAMS)");
        System.out.println("1. Smart Placement Analytics Dashboard");
        System.out.println("2. Top 10 Students by Placement Score");
        System.out.println("3. Filter Students Above CGPA Threshold");
        System.out.println("4. Placement-Eligible Students (Custom Lambda Rule)");
        System.out.println("5. Unique Technical Skills Across Students (distinct + sorted)");
        System.out.println("6. Companies with Highest Number of Openings");
        System.out.println("7. Paginated Student Records (skip + limit)");
        System.out.println("8. Classic TPO Reports (Overall / Branch-Wise / Company-Wise)");
        System.out.println("9. Back to Admin Menu");
        System.out.println("----------------------------------------------------------------");

        int opt = InputHelper.readInt("Select analytics view", 1, 9);
        switch (opt) {
            case 1:
                reportService.displaySmartAnalyticsDashboard();
                break;
            case 2:
                printHeader("TOP 10 STUDENTS BY PLACEMENT SCORE");
                printStudentTable(reportService.getTopStudentsByPlacementScore(10));
                break;
            case 3:
                double minCgpa = InputHelper.readDouble("Enter minimum CGPA threshold", 0.0, 10.0);
                printStudentTable(reportService.getStudentsAboveCgpa(minCgpa));
                break;
            case 4:
                double reqCgpa = InputHelper.readDouble("Required Min CGPA", 0.0, 10.0);
                int maxBl = InputHelper.readInt("Max Active Backlogs", 0, 10);
                EligibilityRule customRule = s -> s.getAcademicRecord() != null
                        && s.getAcademicRecord().getCgpa() >= reqCgpa
                        && s.getAcademicRecord().getActiveBacklogs() <= maxBl;
                List<Student> eligible = reportService.getPlacementEligibleStudents(customRule);
                System.out.printf("%nFound %d eligible students:%n", eligible.size());
                printStudentTable(eligible);
                break;
            case 5:
                List<String> skills = reportService.getUniqueTechnicalSkills();
                printHeader("UNIQUE TECHNICAL SKILLS ACROSS CAMPUS (" + skills.size() + ")");
                System.out.println(skills.isEmpty() ? "No skills recorded." : String.join("  |  ", skills));
                break;
            case 6:
                int topN = InputHelper.readInt("How many top companies to display?", 1, 20);
                List<Map.Entry<Company, Long>> rankedCompanies = reportService.getCompaniesWithMostOpenings(topN);
                printHeader("COMPANIES BY ACTIVE OPENINGS");
                for (Map.Entry<Company, Long> entry : rankedCompanies) {
                    System.out.printf("  • %-24s | Open Drives: %d | Domain: %s%n",
                            entry.getKey().getCompanyName(), entry.getValue(), entry.getKey().getIndustryDomain());
                }
                break;
            case 7:
                int pageSize = InputHelper.readInt("Records per page", 1, 20);
                int pageNum = 1;
                while (true) {
                    Page<Student> page = reportService.getPaginatedStudents(pageNum, pageSize);
                    System.out.printf("%n--- PAGE %d OF %d (Total Records: %d) ---%n",
                            page.getPageNumber(), page.getTotalPages(), page.getTotalItems());
                    printStudentTable(page.getItems());
                    if (page.getTotalPages() <= 1) break;
                    System.out.println("Navigation: 1. Next Page | 2. Prev Page | 3. Exit Pagination");
                    int nav = InputHelper.readInt("Choose", 1, 3);
                    if (nav == 1 && page.hasNext()) pageNum++;
                    else if (nav == 2 && page.hasPrevious()) pageNum--;
                    else if (nav == 3) break;
                    else System.out.println("  [!] Already at boundary page.");
                }
                break;
            case 8:
                reportService.generateOverallPlacementSummary();
                reportService.generateBranchWiseReport();
                reportService.generateCompanyWiseReport();
                break;
            case 9:
                break;
        }
    }

    // --- Module 5: Advanced Student Ranking (Lambdas & Functional Interfaces) ---
    private void advancedRankingMenu(List<Student> students) {
        printHeader("5. ADVANCED STUDENT RANKING (LAMBDAS & STREAMS)");
        if (students == null || students.isEmpty()) {
            System.out.println("No student records available to rank.");
            return;
        }
        System.out.println("1. Rank by CGPA (Descending)");
        System.out.println("2. Rank by Composite Placement Score");
        System.out.println("3. Rank by Technical Skill Count (Lambda Comparator)");
        System.out.println("4. Filter by Custom Eligibility Rule (@FunctionalInterface)");
        System.out.println("5. Top-K Shortlist via PriorityQueue + Method Reference");
        System.out.println("6. Back");
        System.out.println("----------------------------------------------------------------");

        int choice = InputHelper.readInt("Select ranking strategy", 1, 6);
        List<Student> result = Collections.emptyList();
        switch (choice) {
            case 1:
                result = rankingService.rankByCgpa(students);
                break;
            case 2:
                result = rankingService.rankByPlacementScore(students);
                break;
            case 3:
                result = rankingService.rankBySkillCount(students);
                break;
            case 4:
                String branch = InputHelper.readString("Required Branch (or ALL)", false).toUpperCase();
                double minCgpa = InputHelper.readDouble("Minimum CGPA", 0.0, 10.0);
                EligibilityRule branchRule = s -> branch.equals("ALL") || branch.equalsIgnoreCase(s.getDepartment());
                EligibilityRule cgpaRule = s -> s.getAcademicRecord() != null && s.getAcademicRecord().getCgpa() >= minCgpa;
                result = rankingService.filterEligible(students, branchRule.and(cgpaRule));
                break;
            case 5:
                int k = InputHelper.readInt("Enter K (Top candidate count)", 1, students.size());
                System.out.printf("%n--- TOP %d CANDIDATES (PRIORITYQUEUE + CONSUMER) ---%n", k);
                rankingService.forEachTopK(students, k, s -> System.out.printf("  ★ %-18s | Branch: %-5s | Score: %.1f%n",
                        s.getFullName(), s.getDepartment(), RankingService.computeScore(s)));
                return;
            case 6:
                return;
        }
        printStudentTable(result);
    }

    // --- Module 6: CANDIDEX DATA IMPORT / EXPORT CENTER (File Handling) ---
    private void dataImportExportCenterMenu() {
        printHeader("6. CANDIDEX DATA IMPORT / EXPORT CENTER");
        System.out.println("1. Import Students from CSV (FileReader + Validation + MySQL)");
        System.out.println("2. Export Students to CSV (FileWriter)");
        System.out.println("3. Export Company Information to CSV (FileWriter)");
        System.out.println("4. Generate Placement Report in Text Format (FileWriter)");
        System.out.println("5. Create Application Data Backup (FileInputStream / FileOutputStream)");
        System.out.println("6. Back to Admin Menu");
        System.out.println("----------------------------------------------------------------");

        int opt = InputHelper.readInt("Select operation", 1, 6);
        try {
            switch (opt) {
                case 1:
                    String csvPath = InputHelper.readString("Enter CSV path (default: data/sample_students.csv)", true);
                    if (csvPath.isEmpty()) csvPath = "data/sample_students.csv";
                    Map<String, Object> summary = fileDataService.importStudentsFromCsv(csvPath);
                    printHeader("CSV IMPORT SUMMARY");
                    System.out.printf("Total Rows Processed : %s%n", summary.get("totalRows"));
                    System.out.printf("Valid Imported       : %s%n", summary.get("importedCount"));
                    System.out.printf("Duplicates Skipped   : %s%n", summary.get("duplicateCount"));
                    System.out.printf("Invalid Rejected     : %s%n", summary.get("invalidCount"));
                    @SuppressWarnings("unchecked")
                    List<String> errors = (List<String>) summary.get("errors");
                    if (!errors.isEmpty()) {
                        System.out.println("\nIssues Detected:");
                        errors.forEach(err -> System.out.println("  • " + err));
                    }
                    break;
                case 2:
                    String stuOut = fileDataService.exportStudentsToCsv(null);
                    System.out.println("✔ Students exported to: " + stuOut);
                    break;
                case 3:
                    String cmpOut = fileDataService.exportCompaniesToCsv(null);
                    System.out.println("✔ Companies exported to: " + cmpOut);
                    break;
                case 4:
                    String repOut = fileDataService.generateTextPlacementReport(null);
                    System.out.println("✔ Placement report generated at: " + repOut);
                    break;
                case 5:
                    String backupInfo = fileDataService.backupAllApplicationData();
                    System.out.println("✔ Byte-stream backup completed: " + backupInfo);
                    break;
                case 6:
                    return;
            }
        } catch (IOException e) {
            System.err.println("✘ File I/O Error: " + e.getMessage());
        }
    }

    // --- Module 7: Database Operations (JDBC & MySQL) ---
    private void databaseOperationsMenu() {
        printHeader("7. DATABASE OPERATIONS (JDBC & MYSQL)");
        System.out.println("1. Test Physical MySQL Connection (DriverManager + try-with-resources)");
        System.out.println("2. Display JDBC Metadata (from db.properties)");
        System.out.println("3. View JDBC Architecture & PreparedStatement Guide");
        System.out.println("4. Initialize / Verify MySQL Schema Tables");
        System.out.println("5. Push In-Memory Data to MySQL Database");
        System.out.println("6. Reload All Data from MySQL Database");
        System.out.println("7. Live PreparedStatement Student Lookup Demo");
        System.out.println("8. Back");
        System.out.println("----------------------------------------------------------------");

        int choice = InputHelper.readInt("Select an option", 1, 8);
        switch (choice) {
            case 1:
                DBConnectionManager.testConnection();
                break;
            case 2:
                DBConnectionManager.displayMetadata();
                break;
            case 3:
                DBConnectionManager.printJdbcVivaArchitecture();
                break;
            case 4:
                if (DBConnectionManager.initializeSchema()) {
                    dataStore.enableDatabaseSync(true);
                    System.out.println("✔ All 6 MySQL tables verified/created successfully.");
                } else {
                    System.out.println("✘ Schema initialization failed. Check MySQL connection.");
                }
                break;
            case 5:
                dataStore.pushInMemoryToDatabase();
                break;
            case 6:
                if (DBConnectionManager.isDatabaseAvailable()) {
                    dataStore.enableDatabaseSync(true);
                    dataStore.syncFromDatabase();
                    System.out.printf("✔ Reloaded %d students, %d companies, %d drives, %d applications from MySQL.%n",
                            dataStore.getStudentRepository().findAll().size(),
                            dataStore.getDriveRepository().findAllCompanies().size(),
                            dataStore.getDriveRepository().findAllDrives().size(),
                            dataStore.getApplicationRepository().findAll().size());
                } else {
                    System.out.println("✘ MySQL database is unreachable.");
                }
                break;
            case 7:
                String id = InputHelper.readString("Enter Student ID to query via PreparedStatement (e.g. STU-1000)", false).toUpperCase();
                Optional<Student> s = dataStore.getStudentRepository().findByIdFromDatabase(id);
                if (s.isPresent()) {
                    s.get().displayProfile();
                } else {
                    System.out.println("✘ No student found in database for ID: " + id);
                }
                break;
            case 8:
                break;
        }
    }

    private void adminCreateDrive() {
        printHeader("POST NEW PLACEMENT DRIVE");
        List<Company> companies = driveService.getAllCompanies();
        if (companies.isEmpty()) {
            System.out.println("No companies registered yet. Please register a company first.");
            return;
        }

        System.out.println("Available Companies:");
        companies.forEach(c -> System.out.printf("  • [%s] %s (%s)%n",
                c.getUserId(), c.getCompanyName(), c.getIndustryDomain()));

        String companyId = InputHelper.readString("Enter Company ID", false).toUpperCase();
        Company company = companies.stream().filter(c -> c.getUserId().equalsIgnoreCase(companyId)).findFirst().orElse(null);
        if (company == null) {
            System.out.println("✘ Invalid Company ID.");
            return;
        }

        String role = InputHelper.readString("Job Title / Designation", false);
        String desc = InputHelper.readString("Brief Job Description", false);
        double ctc = InputHelper.readDouble("Package CTC in LPA", 1.0, 150.0);
        String loc = InputHelper.readString("Job Location", false);

        System.out.println("\n--- Define Eligibility Criteria ---");
        double minCgpa = InputHelper.readDouble("Minimum CGPA Required", 0.0, 10.0);
        double min10th = InputHelper.readDouble("Minimum 10th Percentage", 0.0, 100.0);
        double min12th = InputHelper.readDouble("Minimum 12th Percentage", 0.0, 100.0);
        int maxBacklogs = InputHelper.readInt("Max Allowed Active Backlogs", 0, 10);
        Set<String> branches = InputHelper.readCommaSeparatedSet("Eligible Branches");
        int batchYear = InputHelper.readInt("Graduation Year (0 for Any)", 0, 2030);

        int deadlineDays = InputHelper.readInt("Application Window in Days", 1, 90);
        String deadlineDate = ValidationUtil.getRelativeDeadlineDays(deadlineDays);

        EligibilityCriteria criteria = new EligibilityCriteria(minCgpa, min10th, min12th, maxBacklogs, branches, batchYear);
        PlacementDrive drive = driveService.createDrive(company.getUserId(), company.getCompanyName(),
                role, desc, ctc, loc, criteria, deadlineDate);

        System.out.println("\n✔ Placement Drive posted successfully!");
        System.out.printf("  Drive ID: %s | Deadline: %s%n", drive.getDriveId(), deadlineDate);
    }

    private void adminCloseDrive() {
        printHeader("CLOSE PLACEMENT DRIVE");
        String driveId = InputHelper.readString("Enter Drive ID to close", false).toUpperCase();
        try {
            driveService.closeDrive(driveId);
            System.out.printf("✔ Placement Drive [%s] has been closed.%n", driveId);
        } catch (CandidexException e) {
            System.err.println("✘ " + e.getMessage());
        }
    }

    private void adminRunBatchProcessing() {
        printHeader("MULTITHREADED APPLICATION BATCH PROCESSOR");
        List<Application> pending = dataStore.getApplicationRepository().findPendingApplications();
        if (pending.isEmpty()) {
            System.out.println("No pending applications found requiring batch verification.");
            return;
        }

        System.out.printf("Found %d pending applications requiring automated verification.%n", pending.size());
        if (InputHelper.readBoolean("Launch parallel worker threads?")) {
            batchProcessingManager.executeBatchProcessing(pending);
        }
    }

    // =========================================================================
    // COMPANY RECRUITER ROLE MENU
    // =========================================================================

    private void handleCompanyMenu(Company company) {
        printHeader("COMPANY RECRUITER PORTAL — " + company.getCompanyName().toUpperCase());
        System.out.println("1. View Company Profile");
        System.out.println("2. Update Profile & HR Contact");
        System.out.println("3. Post a New Placement Drive");
        System.out.println("4. View My Posted Drives");
        System.out.println("5. View Applicants for My Drives");
        System.out.println("6. Advanced Applicant Ranking (Lambdas & Streams)");
        System.out.println("7. Schedule an Interview Round");
        System.out.println("8. Record Interview Result & Feedback");
        System.out.println("9. Extend Final Job Offer (Selection)");
        System.out.println("10. Logout");
        System.out.println("----------------------------------------------------------------");

        int choice = InputHelper.readInt("Select an option", 1, 10);
        switch (choice) {
            case 1:
                company.displayProfile();
                break;
            case 2:
                updateCompanyProfile(company);
                break;
            case 3:
                companyCreateDrive(company);
                break;
            case 4:
                viewCompanyDrives(company);
                break;
            case 5:
                viewCompanyApplicants(company);
                break;
            case 6:
                rankApplicantsMenu(company);
                break;
            case 7:
                scheduleInterviewInteractive();
                break;
            case 8:
                recordInterviewFeedbackInteractive();
                break;
            case 9:
                extendJobOfferInteractive();
                break;
            case 10:
                sessionManager.destroySession();
                System.out.println("\n✔ Recruiter logged out successfully.");
                break;
        }
    }

    private void updateCompanyProfile(Company company) {
        printHeader("UPDATE COMPANY PROFILE");
        String industry = InputHelper.readString("Industry Sector", false);
        String website = InputHelper.readString("Website URL", false);
        String hr = InputHelper.readString("HR Contact Person", false);
        String phone = InputHelper.readPhone("Phone Number");

        try {
            driveService.updateCompanyProfile(company.getUserId(), industry, website, hr, phone);
            System.out.println("\n✔ Company profile updated successfully!");
        } catch (CandidexException e) {
            System.err.println("✘ " + e.getMessage());
        }
    }

    private void companyCreateDrive(Company company) {
        printHeader("POST PLACEMENT DRIVE — " + company.getCompanyName());
        String role = InputHelper.readString("Job Role / Designation", false);
        String desc = InputHelper.readString("Job Description", false);
        double ctc = InputHelper.readDouble("Package CTC in LPA", 1.0, 150.0);
        String loc = InputHelper.readString("Job Location", false);

        System.out.println("\n--- Set Eligibility Criteria ---");
        double minCgpa = InputHelper.readDouble("Minimum CGPA", 0.0, 10.0);
        double min10th = InputHelper.readDouble("Minimum 10th %", 0.0, 100.0);
        double min12th = InputHelper.readDouble("Minimum 12th %", 0.0, 100.0);
        int maxBacklogs = InputHelper.readInt("Max Standing Backlogs", 0, 10);
        Set<String> branches = InputHelper.readCommaSeparatedSet("Eligible Branches");
        int batchYear = InputHelper.readInt("Graduation Year (0 for Any)", 0, 2030);

        int deadlineDays = InputHelper.readInt("Application Window in Days", 1, 60);
        String deadlineDate = ValidationUtil.getRelativeDeadlineDays(deadlineDays);

        EligibilityCriteria criteria = new EligibilityCriteria(minCgpa, min10th, min12th, maxBacklogs, branches, batchYear);
        PlacementDrive drive = driveService.createDrive(company.getUserId(), company.getCompanyName(),
                role, desc, ctc, loc, criteria, deadlineDate);

        System.out.println("\n✔ Placement Drive posted!");
        System.out.printf("  Drive ID: %s | Deadline: %s%n", drive.getDriveId(), deadlineDate);
    }

    private void viewCompanyDrives(Company company) {
        printHeader("POSTED PLACEMENT DRIVES — " + company.getCompanyName());
        List<PlacementDrive> drives = driveService.getDrivesByCompany(company.getUserId());
        if (drives.isEmpty()) {
            System.out.println("No drives posted yet.");
            return;
        }
        drives.forEach(PlacementDrive::displayDriveSummary);
    }

    private void viewCompanyApplicants(Company company) {
        printHeader("APPLICANTS FOR MY DRIVES");
        List<PlacementDrive> drives = driveService.getDrivesByCompany(company.getUserId());
        if (drives.isEmpty()) {
            System.out.println("No drives posted yet.");
            return;
        }

        for (PlacementDrive d : drives) {
            System.out.printf("Drive [%s] - %s (Package: %.2f LPA):%n", d.getDriveId(), d.getJobRole(), d.getPackageCtcLpa());
            List<Application> apps = applicationService.getDriveApplications(d.getDriveId());
            if (apps.isEmpty()) {
                System.out.println("  No applications submitted yet for this drive.");
            } else {
                for (Application a : apps) {
                    System.out.print("  ↳ ");
                    a.displaySummary();
                }
            }
            System.out.println();
        }
    }

    private void rankApplicantsMenu(Company company) {
        printHeader("APPLICANT RANKING & COMPARATOR ENGINE");
        String driveId = InputHelper.readString("Enter Drive ID to rank applicants for", false).toUpperCase();
        List<Application> apps = applicationService.getDriveApplications(driveId);
        if (apps.isEmpty()) {
            System.out.println("No applicants found for this drive.");
            return;
        }

        List<Student> students = new ArrayList<>();
        for (Application a : apps) {
            dataStore.getStudentRepository().findById(a.getStudentId()).ifPresent(students::add);
        }
        advancedRankingMenu(students);
    }

    private void scheduleInterviewInteractive() {
        printHeader("SCHEDULE INTERVIEW ROUND");
        String appId = InputHelper.readString("Enter Application ID (e.g. APP-1000)", false).toUpperCase();
        int roundNum = InputHelper.readInt("Round Number", 1, 10);
        String roundName = InputHelper.readString("Round Name (e.g. Technical Interview 1)", false);
        String dateTime = InputHelper.readString("Interview Date & Time (e.g. 25-11-2026 14:00)", false);
        String mode = InputHelper.readString("Interview Mode (e.g. Online Google Meet / Campus Room 204)", false);

        try {
            Interview interview = applicationService.scheduleRound(appId, roundNum, roundName, dateTime, mode);
            System.out.println("\n✔ Interview scheduled successfully!");
            System.out.printf("  Interview ID: %s | Round: %s%n", interview.getInterviewId(), interview.getRoundName());
        } catch (CandidexException e) {
            System.err.println("✘ " + e.getMessage());
        }
    }

    private void recordInterviewFeedbackInteractive() {
        printHeader("RECORD INTERVIEW RESULT");
        String interviewId = InputHelper.readString("Enter Interview ID (e.g. INT-1001)", false).toUpperCase();

        System.out.println("Select Outcome:");
        System.out.println("1. Cleared Round");
        System.out.println("2. Did Not Clear (Rejected)");
        System.out.println("3. Candidate Absent");

        int outcomeChoice = InputHelper.readInt("Select outcome", 1, 3);
        InterviewStatus status = InterviewStatus.SCHEDULED;
        if (outcomeChoice == 1) status = InterviewStatus.CLEARED;
        else if (outcomeChoice == 2) status = InterviewStatus.REJECTED;
        else if (outcomeChoice == 3) status = InterviewStatus.ABSENT;

        String feedback = InputHelper.readString("Interviewer Comments & Feedback", false);

        try {
            applicationService.updateInterviewResult(interviewId, status, feedback);
            System.out.println("\n✔ Interview feedback recorded successfully!");
        } catch (CandidexException e) {
            System.err.println("✘ " + e.getMessage());
        }
    }

    private void extendJobOfferInteractive() {
        printHeader("EXTEND FINAL JOB OFFER");
        String appId = InputHelper.readString("Enter Application ID to extend offer", false).toUpperCase();
        double packageCtc = InputHelper.readDouble("Final Offered CTC in LPA", 1.0, 150.0);

        try {
            PlacementResult result = applicationService.extendJobOffer(appId, packageCtc);
            System.out.println("\n🎉 CONGRATULATIONS! JOB OFFER EXTENDED!");
            result.displayOffer();
        } catch (CandidexException e) {
            System.err.println("✘ " + e.getMessage());
        }
    }

    // =========================================================================
    // UI FORMATTING UTILITIES
    // =========================================================================

    private void printStudentTable(List<Student> students) {
        if (students == null || students.isEmpty()) {
            System.out.println("No matching student records found.");
            return;
        }
        System.out.printf("%-10s | %-10s | %-18s | %-6s | %-5s | %-5s | %-5s | %-9s%n",
                "ID", "ROLL NO", "FULL NAME", "BRANCH", "CGPA", "BL", "SCORE", "STATUS");
        System.out.println("--------------------------------------------------------------------------------------");
        for (Student s : students) {
            double cgpa = s.getAcademicRecord() != null ? s.getAcademicRecord().getCgpa() : 0.0;
            int bl = s.getAcademicRecord() != null ? s.getAcademicRecord().getActiveBacklogs() : 0;
            double score = StudentPlacementScoreComparator.calculateScore(s);
            System.out.printf("%-10s | %-10s | %-18s | %-6s | %-5.2f | %-5d | %-5.1f | %-9s%n",
                    s.getUserId(), s.getRollNumber(), truncate(s.getFullName(), 18),
                    s.getDepartment(), cgpa, bl, score, (s.isPlaced() ? "PLACED" : "UNPLACED"));
        }
    }

    private String truncate(String str, int maxLen) {
        if (str == null) return "";
        return str.length() <= maxLen ? str : str.substring(0, maxLen - 2) + "..";
    }

    private void printHeader(String title) {
        System.out.println();
        System.out.println("================================================================");
        System.out.printf("  %s%n", title);
        System.out.println("================================================================");
    }
}
