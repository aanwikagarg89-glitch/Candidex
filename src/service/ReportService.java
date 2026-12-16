package service;

import model.Application;
import model.Company;
import model.PlacementDrive;
import model.PlacementResult;
import model.Student;
import model.enums.ApplicationStatus;
import repository.ApplicationRepository;
import repository.DriveRepository;
import repository.StudentRepository;
import utils.Page;
import utils.StudentCGPAComparator;
import utils.StudentPlacementScoreComparator;

import java.util.*;
import java.util.stream.Collectors;

/**
 * CANDIDEX PLACEMENT ANALYTICS ENGINE & Institutional Reporting Service.
 * Uses Java Streams (filter, map, flatMap, sorted, distinct, limit, skip, collect)
 * and Lambda expressions for live analytical queries and TPO reports.
 */
public class ReportService {

    private final StudentRepository studentRepository;
    private final DriveRepository driveRepository;
    private final ApplicationRepository applicationRepository;

    public ReportService(StudentRepository studentRepo, DriveRepository driveRepo,
                         ApplicationRepository appRepo) {
        this.studentRepository = studentRepo;
        this.driveRepository = driveRepo;
        this.applicationRepository = appRepo;
    }

    // =========================================================================
    // STREAM-POWERED PLACEMENT ANALYTICS ENGINE (Lectures 45-46)
    // =========================================================================

    /**
     * 1. Top N (e.g. Top 10) students based on holistic placement score.
     */
    public List<Student> getTopStudentsByPlacementScore(int limit) {
        return studentRepository.findAll().stream()
                .sorted(new StudentPlacementScoreComparator())
                .limit(limit)
                .collect(Collectors.toList());
    }

    /**
     * 2. Students with CGPA above or equal to a given threshold, sorted descending.
     */
    public List<Student> getStudentsAboveCgpa(double minCgpa) {
        return studentRepository.findAll().stream()
                .filter(s -> s.getAcademicRecord() != null && s.getAcademicRecord().getCgpa() >= minCgpa)
                .sorted(new StudentCGPAComparator())
                .collect(Collectors.toList());
    }

    /**
     * 3. Placement-eligible students evaluated via a custom EligibilityRule lambda.
     */
    public List<Student> getPlacementEligibleStudents(EligibilityRule rule) {
        return studentRepository.findAll().stream()
                .filter(rule::test)
                .sorted(new StudentCGPAComparator())
                .collect(Collectors.toList());
    }

    /**
     * 4. Unique technical skills across all students using flatMap, map, distinct, sorted.
     */
    public List<String> getUniqueTechnicalSkills() {
        return studentRepository.findAll().stream()
                .flatMap(s -> s.getSkills().stream())
                .map(String::trim)
                .filter(skill -> !skill.isEmpty())
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .collect(Collectors.toList());
    }

    /**
     * 5. Companies ranked by highest number of active job openings (open drives).
     */
    public List<Map.Entry<Company, Long>> getCompaniesWithMostOpenings(int limit) {
        List<PlacementDrive> openDrives = driveRepository.findOpenDrives();
        return driveRepository.findAllCompanies().stream()
                .map(company -> {
                    long openings = openDrives.stream()
                            .filter(d -> d.getCompanyId().equalsIgnoreCase(company.getUserId()))
                            .count();
                    return new AbstractMap.SimpleEntry<>(company, openings);
                })
                .sorted((e1, e2) -> Long.compare(e2.getValue(), e1.getValue()))
                .limit(limit)
                .collect(Collectors.toList());
    }

    /**
     * 6. Paginated student records using Stream skip() and limit() wrapped in generic Page&lt;Student&gt;.
     */
    public Page<Student> getPaginatedStudents(int pageNumber, int pageSize) {
        List<Student> ranked = studentRepository.findAll().stream()
                .sorted(new StudentCGPAComparator())
                .collect(Collectors.toList());
        return Page.of(ranked, pageNumber, pageSize);
    }

    /**
     * 7. Application status breakdown using Stream groupingBy.
     */
    public Map<ApplicationStatus, Long> getApplicationStatusBreakdown() {
        return applicationRepository.findAll().stream()
                .collect(Collectors.groupingBy(Application::getStatus, Collectors.counting()));
    }

    /**
     * 8. Average CGPA across registered students computed using Stream mapToDouble().
     */
    public double getAverageCgpa() {
        return studentRepository.findAll().stream()
                .filter(s -> s.getAcademicRecord() != null)
                .mapToDouble(s -> s.getAcademicRecord().getCgpa())
                .average()
                .orElse(0.0);
    }

    /**
     * Displays the unified Smart Placement Analytics Dashboard.
     */
    public void displaySmartAnalyticsDashboard() {
        List<Student> students = studentRepository.findAll();
        List<Company> companies = driveRepository.findAllCompanies();
        List<Application> applications = applicationRepository.findAll();

        // Standard baseline eligibility rule: CGPA >= 6.5 and 0 active backlogs
        EligibilityRule baselineRule = s -> s.getAcademicRecord() != null
                && s.getAcademicRecord().getCgpa() >= 6.5
                && s.getAcademicRecord().getActiveBacklogs() == 0;
        long eligibleCount = getPlacementEligibleStudents(baselineRule).size();

        System.out.println("================================================================");
        System.out.println("          CANDIDEX SMART PLACEMENT ANALYTICS ENGINE             ");
        System.out.println("================================================================");
        System.out.printf("Total Registered Students        : %d%n", students.size());
        System.out.printf("Placement-Eligible (CGPA>=6.5,0B): %d%n", eligibleCount);
        System.out.printf("Average Student CGPA             : %.2f%n", getAverageCgpa());
        System.out.printf("Total Registered Companies       : %d%n", companies.size());
        System.out.printf("Active Open Placement Drives     : %d%n", driveRepository.findOpenDrives().size());
        System.out.printf("Total Placement Applications     : %d%n", applications.size());
        System.out.println("----------------------------------------------------------------");
        System.out.println("Application Status Breakdown:");
        Map<ApplicationStatus, Long> breakdown = getApplicationStatusBreakdown();
        if (breakdown.isEmpty()) {
            System.out.println("  No applications submitted yet.");
        } else {
            breakdown.forEach((status, count) ->
                    System.out.printf("  • %-26s : %d%n", status.getDescription(), count));
        }

        System.out.println("----------------------------------------------------------------");
        System.out.println("Top Performing Students (Top 5 by Placement Score):");
        List<Student> topPerformers = getTopStudentsByPlacementScore(5);
        for (int i = 0; i < topPerformers.size(); i++) {
            Student s = topPerformers.get(i);
            double cgpa = s.getAcademicRecord() != null ? s.getAcademicRecord().getCgpa() : 0.0;
            double score = StudentPlacementScoreComparator.calculateScore(s);
            System.out.printf("  #%d %-18s (%s) | CGPA: %.2f | Score: %.1f%n",
                    (i + 1), s.getFullName(), s.getDepartment(), cgpa, score);
        }
        System.out.println("================================================================");
    }

    // =========================================================================
    // CLASSIC TPO REPORTS (Preserved)
    // =========================================================================

    public void generateOverallPlacementSummary() {
        List<Student> allStudents = studentRepository.findAll();
        List<PlacementResult> allResults = applicationRepository.findAllResults();
        int totalStudents = allStudents.size();
        int placedCount = studentRepository.findPlaced().size();
        int unplacedCount = studentRepository.findUnplaced().size();
        double placementPercentage = (totalStudents > 0) ? ((double) placedCount / totalStudents) * 100.0 : 0.0;

        double highestCtc = allResults.stream()
                .mapToDouble(PlacementResult::getOfferedCtcLpa)
                .max()
                .orElse(0.0);
        double avgCtc = allResults.stream()
                .mapToDouble(PlacementResult::getOfferedCtcLpa)
                .average()
                .orElse(0.0);

        System.out.println("================================================================");
        System.out.println("             INSTITUTIONAL PLACEMENT SUMMARY                    ");
        System.out.println("================================================================");
        System.out.printf("Total Registered Students : %d%n", totalStudents);
        System.out.printf("Total Students Placed     : %d%n", placedCount);
        System.out.printf("Total Students Seeking    : %d%n", unplacedCount);
        System.out.printf("Average Student CGPA      : %.2f%n", getAverageCgpa());
        System.out.printf("Placement Conversion Rate : %.2f%%%n", placementPercentage);
        System.out.printf("Total Job Offers Extended : %d%n", allResults.size());
        System.out.printf("Highest Offered Package   : %.2f LPA%n", highestCtc);
        System.out.printf("Average Offered Package   : %.2f LPA%n", avgCtc);
        System.out.println("================================================================");
    }

    public void generateBranchWiseReport() {
        List<Student> allStudents = studentRepository.findAll();
        if (allStudents.isEmpty()) {
            System.out.println("No student records available for branch-wise analysis.");
            return;
        }

        Map<String, List<Student>> byBranch = allStudents.stream()
                .collect(Collectors.groupingBy(
                        s -> s.getDepartment() != null ? s.getDepartment().toUpperCase() : "GENERAL",
                        TreeMap::new,
                        Collectors.toList()
                ));

        System.out.println("================================================================");
        System.out.println("            BRANCH-WISE PLACEMENT STATISTICS                    ");
        System.out.println("================================================================");
        System.out.printf("%-12s | %-12s | %-12s | %-12s%n", "BRANCH", "REGISTERED", "PLACED", "PLACEMENT %");
        System.out.println("----------------------------------------------------------------");
        byBranch.forEach((branch, list) -> {
            long total = list.size();
            long placed = list.stream().filter(Student::isPlaced).count();
            double pct = (total > 0) ? ((double) placed / total) * 100.0 : 0.0;
            System.out.printf("%-12s | %-12d | %-12d | %-11.2f%%%n", branch, total, placed, pct);
        });
        System.out.println("================================================================");
    }

    public void generateCompanyWiseReport() {
        List<PlacementResult> allResults = applicationRepository.findAllResults();
        if (allResults.isEmpty()) {
            System.out.println("No job offers have been finalized yet.");
            return;
        }

        Map<String, List<PlacementResult>> byCompany = allResults.stream()
                .collect(Collectors.groupingBy(PlacementResult::getCompanyName, TreeMap::new, Collectors.toList()));

        System.out.println("================================================================");
        System.out.println("              COMPANY-WISE RECRUITMENT REPORT                   ");
        System.out.println("================================================================");
        System.out.printf("%-24s | %-12s | %-15s%n", "COMPANY NAME", "SELECTIONS", "AVG PACKAGE");
        System.out.println("----------------------------------------------------------------");
        byCompany.forEach((company, offers) -> {
            double avg = offers.stream().mapToDouble(PlacementResult::getOfferedCtcLpa).average().orElse(0.0);
            System.out.printf("%-24s | %-12d | %-14.2f LPA%n", company, offers.size(), avg);
        });
        System.out.println("================================================================");
    }
}
