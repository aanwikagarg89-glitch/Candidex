package service;

import exceptions.CandidexException;
import exceptions.InvalidAcademicDataException;
import model.AcademicRecord;
import model.Student;
import repository.ApplicationRepository;
import repository.StudentRepository;
import utils.ValidationUtil;

import java.util.List;
import java.util.Optional;

/**
 * Service managing student profile, CRUD operations, academic updates, and skill tags.
 */
public class StudentService {

    private final StudentRepository studentRepository;
    private final ApplicationRepository applicationRepository;

    public StudentService(StudentRepository studentRepository, ApplicationRepository applicationRepository) {
        this.studentRepository = studentRepository;
        this.applicationRepository = applicationRepository;
    }

    public Student getStudent(String studentId) throws CandidexException {
        Optional<Student> opt = studentRepository.isDbSyncEnabled()
                ? studentRepository.findByIdFromDatabase(studentId)
                : studentRepository.findById(studentId);
        return opt.orElseThrow(() -> new CandidexException("Student not found for ID: " + studentId));
    }

    public List<Student> getAllStudents() {
        return studentRepository.isDbSyncEnabled()
                ? studentRepository.findAllFromDatabase()
                : studentRepository.findAll();
    }

    public void updateBasicDetails(String studentId, String fullName, String phone, String department)
            throws CandidexException {
        if (!ValidationUtil.isNotEmpty(fullName)) {
            throw new CandidexException("Full Name cannot be empty.");
        }
        if (!ValidationUtil.isValidPhone(phone)) {
            throw new CandidexException("Invalid phone number format.");
        }
        if (!ValidationUtil.isNotEmpty(department)) {
            throw new CandidexException("Department cannot be empty.");
        }

        Student student = getStudent(studentId);
        student.setFullName(fullName.trim());
        student.setPhoneNumber(phone.trim());
        student.setDepartment(department.trim().toUpperCase());
        studentRepository.save(student);
    }

    public void updateAcademicRecord(String studentId, double cgpa, double tenth, double twelfth,
                                     int activeBacklogs, int historyBacklogs, int gradYear)
            throws CandidexException, InvalidAcademicDataException {
        Student student = getStudent(studentId);
        AcademicRecord newRecord = new AcademicRecord(cgpa, tenth, twelfth, activeBacklogs, historyBacklogs, gradYear);
        student.setAcademicRecord(newRecord);
        studentRepository.save(student);
    }

    public void addSkill(String studentId, String skill) throws CandidexException {
        Student student = getStudent(studentId);
        student.addSkill(skill);
        studentRepository.save(student);
    }

    public boolean removeSkill(String studentId, String skill) throws CandidexException {
        Student student = getStudent(studentId);
        boolean removed = student.removeSkill(skill);
        if (removed) {
            studentRepository.save(student);
        }
        return removed;
    }

    /**
     * Deletes a student after validating that the student is not already placed.
     */
    public void deleteStudent(String studentId) throws CandidexException {
        Student student = getStudent(studentId);
        if (student.isPlaced()) {
            throw new CandidexException("Deletion blocked: Student [" + studentId + "] is already PLACED.");
        }
        if (applicationRepository != null) {
            applicationRepository.removeByStudentId(studentId);
        }
        boolean deleted = studentRepository.deleteById(studentId);
        if (!deleted) {
            throw new CandidexException("Failed to delete student [" + studentId + "].");
        }
    }
}
