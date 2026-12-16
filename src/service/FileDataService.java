package service;

import exceptions.CandidexException;
import exceptions.InvalidAcademicDataException;
import model.AcademicRecord;
import model.Application;
import model.Company;
import model.PlacementResult;
import model.Student;
import repository.ApplicationRepository;
import repository.DriveRepository;
import repository.StudentRepository;
import utils.IdGenerator;
import utils.StudentPlacementScoreComparator;
import utils.ValidationUtil;

import java.io.*;
import java.util.*;

/**
 * CANDIDEX DATA IMPORT / EXPORT & FILE HANDLING SERVICE.
 * Integrates Byte Streams (FileInputStream, FileOutputStream),
 * Character Streams (FileReader, FileWriter, BufferedReader, BufferedWriter),
 * StreamTokenizer, Collections validation, and MySQL persistence.
 */
public class FileDataService {

    private static final String EXPORTS_DIR = "exports";
    private static final String BACKUPS_DIR = "backups";

    private final StudentRepository studentRepository;
    private final DriveRepository driveRepository;
    private final ApplicationRepository applicationRepository;

    public FileDataService(StudentRepository studentRepo, DriveRepository driveRepo,
                           ApplicationRepository appRepo) {
        this.studentRepository = studentRepo;
        this.driveRepository = driveRepo;
        this.applicationRepository = appRepo;
    }

    private void ensureDirectory(String dirName) {
        File dir = new File(dirName);
        if (!dir.exists()) {
            dir.mkdirs();
        }
    }

    // =========================================================================
    // 1. CHARACTER STREAMS: EXPORT STUDENTS & COMPANIES TO CSV (FileWriter)
    // =========================================================================

    public String exportStudentsToCsv(String filePath) throws IOException {
        ensureDirectory(EXPORTS_DIR);
        String target = (filePath == null || filePath.trim().isEmpty())
                ? EXPORTS_DIR + File.separator + "students_export.csv"
                : filePath.trim();

        List<Student> students = studentRepository.findAll();
        try (FileWriter fw = new FileWriter(target);
             BufferedWriter bw = new BufferedWriter(fw)) {

            bw.write("user_id,full_name,email,phone,roll_number,department,cgpa,tenth_pct,twelfth_pct,active_backlogs,history_backlogs,grad_year,skills,placed");
            bw.newLine();

            for (Student s : students) {
                AcademicRecord rec = s.getAcademicRecord();
                double cgpa = rec != null ? rec.getCgpa() : 0.0;
                double tenth = rec != null ? rec.getTenthPercentage() : 0.0;
                double twelfth = rec != null ? rec.getTwelfthPercentage() : 0.0;
                int active = rec != null ? rec.getActiveBacklogs() : 0;
                int history = rec != null ? rec.getTotalHistoryBacklogs() : 0;
                int gradYear = rec != null ? rec.getGraduationYear() : 2026;
                String skillsJoined = String.join(";", s.getSkills());

                bw.write(String.format("%s,%s,%s,%s,%s,%s,%.2f,%.1f,%.1f,%d,%d,%d,%s,%b",
                        escapeCsv(s.getUserId()),
                        escapeCsv(s.getFullName()),
                        escapeCsv(s.getEmail()),
                        escapeCsv(s.getPhoneNumber()),
                        escapeCsv(s.getRollNumber()),
                        escapeCsv(s.getDepartment()),
                        cgpa, tenth, twelfth, active, history, gradYear,
                        escapeCsv(skillsJoined),
                        s.isPlaced()));
                bw.newLine();
            }
        }
        return target;
    }

    public String exportCompaniesToCsv(String filePath) throws IOException {
        ensureDirectory(EXPORTS_DIR);
        String target = (filePath == null || filePath.trim().isEmpty())
                ? EXPORTS_DIR + File.separator + "companies_export.csv"
                : filePath.trim();

        List<Company> companies = driveRepository.findAllCompanies();
        try (FileWriter fw = new FileWriter(target);
             BufferedWriter bw = new BufferedWriter(fw)) {

            bw.write("company_id,company_name,email,phone,industry_domain,website_url,hr_contact,open_drives");
            bw.newLine();

            for (Company c : companies) {
                long openDrives = driveRepository.findDrivesByCompanyId(c.getUserId()).stream()
                        .filter(d -> d.isOpen())
                        .count();
                bw.write(String.format("%s,%s,%s,%s,%s,%s,%s,%d",
                        escapeCsv(c.getUserId()),
                        escapeCsv(c.getCompanyName()),
                        escapeCsv(c.getEmail()),
                        escapeCsv(c.getPhoneNumber()),
                        escapeCsv(c.getIndustryDomain()),
                        escapeCsv(c.getWebsiteUrl()),
                        escapeCsv(c.getHrContactPerson()),
                        openDrives));
                bw.newLine();
            }
        }
        return target;
    }

    // =========================================================================
    // 2. CHARACTER STREAMS: GENERATE PLACEMENT REPORT IN TEXT FORMAT (FileWriter)
    // =========================================================================

    public String generateTextPlacementReport(String filePath) throws IOException {
        ensureDirectory(EXPORTS_DIR);
        String target = (filePath == null || filePath.trim().isEmpty())
                ? EXPORTS_DIR + File.separator + "placement_report.txt"
                : filePath.trim();

        List<Student> students = studentRepository.findAll();
        List<Company> companies = driveRepository.findAllCompanies();
        List<Application> applications = applicationRepository.findAll();
        List<PlacementResult> results = applicationRepository.findAllResults();

        double avgCgpa = students.stream()
                .filter(s -> s.getAcademicRecord() != null)
                .mapToDouble(s -> s.getAcademicRecord().getCgpa())
                .average()
                .orElse(0.0);
        long placedCount = students.stream().filter(Student::isPlaced).count();

        try (FileWriter fw = new FileWriter(target);
             BufferedWriter bw = new BufferedWriter(fw)) {

            bw.write("================================================================\n");
            bw.write("           CANDIDEX OFFICIAL PLACEMENT REPORT                   \n");
            bw.write("================================================================\n");
            bw.write("Generated At: " + ValidationUtil.getCurrentDateTimeFormatted() + "\n\n");

            bw.write("1. OVERALL PLACEMENT STATISTICS\n");
            bw.write("----------------------------------------------------------------\n");
            bw.write(String.format("Total Registered Students : %d%n", students.size()));
            bw.write(String.format("Total Students Placed     : %d%n", placedCount));
            bw.write(String.format("Average Student CGPA      : %.2f%n", avgCgpa));
            bw.write(String.format("Total Companies           : %d%n", companies.size()));
            bw.write(String.format("Total Applications        : %d%n", applications.size()));
            bw.write(String.format("Total Final Offers        : %d%n%n", results.size()));

            bw.write("2. STUDENT PLACEMENT SCORE RANKINGS\n");
            bw.write("----------------------------------------------------------------\n");
            List<Student> ranked = new ArrayList<>(students);
            ranked.sort(new StudentPlacementScoreComparator());
            int rank = 1;
            for (Student s : ranked) {
                double cgpa = s.getAcademicRecord() != null ? s.getAcademicRecord().getCgpa() : 0.0;
                double score = StudentPlacementScoreComparator.calculateScore(s);
                bw.write(String.format("#%-3d %-10s | %-18s | %-6s | CGPA: %.2f | Score: %.1f | %s%n",
                        rank++, s.getRollNumber(), s.getFullName(), s.getDepartment(),
                        cgpa, score, s.isPlaced() ? "PLACED" : "SEEKING"));
            }

            bw.write("\n3. RECRUITING COMPANIES\n");
            bw.write("----------------------------------------------------------------\n");
            for (Company c : companies) {
                bw.write(String.format("%-10s | %-22s | %-20s | HR: %s%n",
                        c.getUserId(), c.getCompanyName(), c.getIndustryDomain(), c.getHrContactPerson()));
            }

            bw.write("\n4. PLACEMENT APPLICATIONS\n");
            bw.write("----------------------------------------------------------------\n");
            for (Application a : applications) {
                bw.write(String.format("%-10s | %-18s | %-18s | %-22s | %s%n",
                        a.getApplicationId(), a.getStudentName(), a.getCompanyName(),
                        a.getJobRole(), a.getStatus().getDescription()));
            }
            bw.write("================================================================\n");
        }
        return target;
    }

    // =========================================================================
    // 3. CHARACTER STREAMS: READ STUDENT INFORMATION & SMART CSV IMPORT (FileReader)
    // =========================================================================

    public List<String> readFileLines(String filePath) throws IOException {
        List<String> lines = new ArrayList<>();
        try (FileReader fr = new FileReader(filePath);
             BufferedReader br = new BufferedReader(fr)) {
            String line;
            while ((line = br.readLine()) != null) {
                lines.add(line);
            }
        }
        return lines;
    }

    /**
     * Imports student records from a CSV file with validation, duplicate detection,
     * Java Collection staging, and persistence to repository & MySQL.
     * Expected CSV columns:
     * [student_id(optional/AUTO)],full_name,email,password,phone,roll_number,department,cgpa,tenth_pct,twelfth_pct,active_backlogs,history_backlogs,grad_year,skills(semicolon-separated)
     */
    public Map<String, Object> importStudentsFromCsv(String csvPath) throws IOException {
        File file = new File(csvPath);
        if (!file.exists() || !file.isFile()) {
            throw new FileNotFoundException("CSV file not found: " + csvPath);
        }

        List<Student> validStagedStudents = new ArrayList<>();
        List<String> errorLog = new ArrayList<>();
        Set<String> seenIdsInBatch = new HashSet<>();
        Set<String> seenRollsInBatch = new HashSet<>();
        Set<String> seenEmailsInBatch = new HashSet<>();

        int totalRows = 0;
        int duplicates = 0;
        int invalid = 0;

        try (FileReader fr = new FileReader(file);
             BufferedReader br = new BufferedReader(fr)) {

            String line;
            int lineNum = 0;
            while ((line = br.readLine()) != null) {
                lineNum++;
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;

                // Skip header line if present
                if (lineNum == 1 && trimmed.toLowerCase().contains("full_name") && trimmed.toLowerCase().contains("cgpa")) {
                    continue;
                }

                totalRows++;
                String[] cols = trimmed.split(",", -1);
                if (cols.length < 13) {
                    invalid++;
                    errorLog.add("Line " + lineNum + ": Expected at least 13 comma-separated columns, found " + cols.length);
                    continue;
                }

                try {
                    String rawId = cols[0].trim();
                    String studentId = (rawId.isEmpty() || rawId.equalsIgnoreCase("AUTO"))
                            ? IdGenerator.generateStudentId()
                            : rawId.toUpperCase();
                    String fullName = cols[1].trim();
                    String email = cols[2].trim().toLowerCase();
                    String password = cols[3].trim().isEmpty() ? "pass123" : cols[3].trim();
                    String phone = cols[4].trim();
                    String rollNumber = cols[5].trim().toUpperCase();
                    String department = cols[6].trim().toUpperCase();

                    double cgpa = Double.parseDouble(cols[7].trim());
                    double tenth = Double.parseDouble(cols[8].trim());
                    double twelfth = Double.parseDouble(cols[9].trim());
                    int activeBacklogs = Integer.parseInt(cols[10].trim());
                    int historyBacklogs = Integer.parseInt(cols[11].trim());
                    int gradYear = Integer.parseInt(cols[12].trim());
                    String skillsRaw = cols.length > 13 ? cols[13].trim() : "";

                    // Field validation
                    if (!ValidationUtil.isNotEmpty(fullName) || !ValidationUtil.isNotEmpty(department)) {
                        throw new CandidexException("Missing student name or department.");
                    }
                    if (!ValidationUtil.isValidEmail(email)) {
                        throw new CandidexException("Invalid email '" + email + "'.");
                    }
                    if (!ValidationUtil.isValidPhone(phone)) {
                        throw new CandidexException("Invalid phone '" + phone + "'.");
                    }
                    if (!ValidationUtil.isValidRollNumber(rollNumber)) {
                        throw new CandidexException("Invalid roll number '" + rollNumber + "'.");
                    }

                    // Duplicate checks against existing DB/Memory AND current CSV batch
                    if (studentRepository.findById(studentId).isPresent() || !seenIdsInBatch.add(studentId)) {
                        duplicates++;
                        errorLog.add("Line " + lineNum + ": Duplicate Student ID [" + studentId + "] skipped.");
                        continue;
                    }
                    if (studentRepository.existsByRollNumber(rollNumber) || !seenRollsInBatch.add(rollNumber)) {
                        duplicates++;
                        errorLog.add("Line " + lineNum + ": Duplicate Roll Number [" + rollNumber + "] skipped.");
                        continue;
                    }
                    if (studentRepository.existsByEmail(email) || !seenEmailsInBatch.add(email)) {
                        duplicates++;
                        errorLog.add("Line " + lineNum + ": Duplicate Email [" + email + "] skipped.");
                        continue;
                    }

                    AcademicRecord record = new AcademicRecord(cgpa, tenth, twelfth, activeBacklogs, historyBacklogs, gradYear);
                    Student student = new Student(studentId, fullName, email, password, phone, rollNumber, department, record, false);
                    if (!skillsRaw.isEmpty()) {
                        student.addSkills(skillsRaw.split("[;|]"));
                    }
                    validStagedStudents.add(student);

                } catch (NumberFormatException e) {
                    invalid++;
                    errorLog.add("Line " + lineNum + ": Invalid numeric academic value (" + e.getMessage() + ").");
                } catch (CandidexException e) {
                    invalid++;
                    errorLog.add("Line " + lineNum + ": " + e.getMessage());
                }
            }
        }

        // Persist valid staged collection into Repository + MySQL
        for (Student validStudent : validStagedStudents) {
            studentRepository.save(validStudent);
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalRows", totalRows);
        summary.put("importedCount", validStagedStudents.size());
        summary.put("duplicateCount", duplicates);
        summary.put("invalidCount", invalid);
        summary.put("errors", errorLog);
        return summary;
    }

    // =========================================================================
    // 4. STREAMTOKENIZER: PARSE STRUCTURED TEXT RECORDS (Lecture 51)
    // =========================================================================

    /**
     * Parses structured whitespace-delimited student academic records using java.io.StreamTokenizer.
     * Format per line: RollNumber Name Department CGPA ActiveBacklogs
     */
    public List<String> parseStructuredTextWithStreamTokenizer(String filePath) throws IOException {
        List<String> parsedEntries = new ArrayList<>();
        try (FileReader fr = new FileReader(filePath);
             BufferedReader br = new BufferedReader(fr)) {

            StreamTokenizer tokenizer = new StreamTokenizer(br);
            tokenizer.resetSyntax();
            tokenizer.wordChars('a', 'z');
            tokenizer.wordChars('A', 'Z');
            tokenizer.wordChars('0', '9');
            tokenizer.wordChars('_', '_');
            tokenizer.wordChars('-', '-');
            tokenizer.whitespaceChars(' ', ' ');
            tokenizer.whitespaceChars('\t', '\t');
            tokenizer.parseNumbers();
            tokenizer.eolIsSignificant(true);
            tokenizer.commentChar('#');

            List<String> rowTokens = new ArrayList<>();
            int tokenType;
            while ((tokenType = tokenizer.nextToken()) != StreamTokenizer.TT_EOF) {
                if (tokenType == StreamTokenizer.TT_WORD) {
                    rowTokens.add(tokenizer.sval);
                } else if (tokenType == StreamTokenizer.TT_NUMBER) {
                    if (tokenizer.nval == Math.floor(tokenizer.nval)) {
                        rowTokens.add(String.valueOf((int) tokenizer.nval));
                    } else {
                        rowTokens.add(String.format("%.2f", tokenizer.nval));
                    }
                } else if (tokenType == StreamTokenizer.TT_EOL) {
                    if (!rowTokens.isEmpty()) {
                        parsedEntries.add(formatTokenizedRow(rowTokens));
                        rowTokens.clear();
                    }
                }
            }
            if (!rowTokens.isEmpty()) {
                parsedEntries.add(formatTokenizedRow(rowTokens));
            }
        }
        return parsedEntries;
    }

    private String formatTokenizedRow(List<String> tokens) {
        if (tokens.size() >= 5) {
            return String.format("Roll: %-10s | Name: %-16s | Branch: %-6s | CGPA: %-5s | Backlogs: %s",
                    tokens.get(0), tokens.get(1), tokens.get(2), tokens.get(3), tokens.get(4));
        }
        return "Tokens: " + String.join(" | ", tokens);
    }

    // =========================================================================
    // 5. BYTE STREAMS: BACKUP APPLICATION DATA (FileInputStream & FileOutputStream)
    // =========================================================================

    /**
     * Copies a file byte-for-byte using FileInputStream and FileOutputStream.
     * Returns total bytes written.
     */
    public long copyFileUsingByteStreams(String sourcePath, String destPath) throws IOException {
        File source = new File(sourcePath);
        if (!source.exists()) {
            throw new FileNotFoundException("Source file not found for backup: " + sourcePath);
        }
        File dest = new File(destPath);
        if (dest.getParentFile() != null) {
            dest.getParentFile().mkdirs();
        }

        long totalBytes = 0;
        byte[] buffer = new byte[4096];
        try (FileInputStream fis = new FileInputStream(source);
             FileOutputStream fos = new FileOutputStream(dest)) {
            int bytesRead;
            while ((bytesRead = fis.read(buffer)) != -1) {
                fos.write(buffer, 0, bytesRead);
                totalBytes += bytesRead;
            }
        }
        return totalBytes;
    }

    /**
     * Exports fresh CSVs and report, then creates a timestamped backup folder
     * using Byte Streams (FileInputStream / FileOutputStream).
     */
    public String backupAllApplicationData() throws IOException {
        String studentsCsv = exportStudentsToCsv(null);
        String companiesCsv = exportCompaniesToCsv(null);
        String reportTxt = generateTextPlacementReport(null);

        String stamp = String.valueOf(System.currentTimeMillis());
        String backupSubDir = BACKUPS_DIR + File.separator + "backup_" + stamp;
        ensureDirectory(backupSubDir);

        long totalBytes = 0;
        totalBytes += copyFileUsingByteStreams(studentsCsv, backupSubDir + File.separator + "students_backup.csv");
        totalBytes += copyFileUsingByteStreams(companiesCsv, backupSubDir + File.separator + "companies_backup.csv");
        totalBytes += copyFileUsingByteStreams(reportTxt, backupSubDir + File.separator + "placement_report_backup.txt");

        return backupSubDir + " (" + totalBytes + " bytes backed up)";
    }

    private String escapeCsv(String val) {
        if (val == null) return "";
        return val.replace(",", " ");
    }
}
