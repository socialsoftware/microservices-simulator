package pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.execution.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.execution.*;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.DeleteCourseExecutionEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.DisenrollStudentFromCourseExecutionEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.course.aggregate.CourseDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.exception.QuizzesFull2ErrorMessage;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.exception.QuizzesFull2Exception;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.execution.aggregate.Execution;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.execution.aggregate.ExecutionCustomRepository;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.execution.aggregate.ExecutionDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.execution.aggregate.ExecutionFactory;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.execution.aggregate.ExecutionStudent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.user.aggregate.UserDto;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class ExecutionService {
    private final ExecutionCustomRepository executionCustomRepository;
    private final ExecutionFactory executionFactory;
    private final UnitOfWorkService unitOfWorkService;
    private final AggregateIdGeneratorService aggregateIdGeneratorService;

    public ExecutionService(ExecutionCustomRepository executionCustomRepository,
                            ExecutionFactory executionFactory,
                            UnitOfWorkService unitOfWorkService,
                            AggregateIdGeneratorService aggregateIdGeneratorService) {
        this.executionCustomRepository = executionCustomRepository;
        this.executionFactory = executionFactory;
        this.unitOfWorkService = unitOfWorkService;
        this.aggregateIdGeneratorService = aggregateIdGeneratorService;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public ExecutionDto getExecutionById(GetExecutionByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return executionFactory.createExecutionDto(
                (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(command.getExecutionAggregateId(), unitOfWork));
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<ExecutionDto> getExecutions(GetExecutionsCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return executionCustomRepository.findAllExecutionIds().stream()
                .map(executionAggregateId -> executionFactory.createExecutionDto(
                        (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(executionAggregateId, unitOfWork)))
                .collect(Collectors.toList());
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<ExecutionDto> getUserExecutions(GetUserExecutionsCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return executionCustomRepository.findExecutionIdsByStudent(command.getUserAggregateId()).stream()
                .map(executionAggregateId -> executionFactory.createExecutionDto(
                        (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(executionAggregateId, unitOfWork)))
                .collect(Collectors.toList());
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public ExecutionDto createExecution(CreateExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        ExecutionDto executionDto = command.getExecutionDto();
        CourseDto courseDto = command.getCourseDto();
        checkNoDuplicateCourseExecution(executionDto.getAcronym(), executionDto.getAcademicTerm(), unitOfWork);

        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();
        Execution execution = executionFactory.createExecution(aggregateId, courseDto.getAggregateId(),
                courseDto.getName(), courseDto.getType(), executionDto.getAcronym(),
                executionDto.getAcademicTerm(), executionDto.getEndDate());

        unitOfWorkService.registerChanged(execution, unitOfWork);
        return executionFactory.createExecutionDto(execution);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateExecution(UpdateExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Execution oldExecution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                command.getExecutionAggregateId(), unitOfWork);
        Execution newExecution = executionFactory.createExecutionCopy(oldExecution);

        newExecution.setAcronym(command.getAcronym());
        newExecution.setAcademicTerm(command.getAcademicTerm());

        unitOfWorkService.registerChanged(newExecution, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void enrollStudent(EnrollStudentInExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        UserDto userDto = command.getUserDto();
        if (!Boolean.TRUE.equals(userDto.isActive())) {
            throw new QuizzesFull2Exception(QuizzesFull2ErrorMessage.INACTIVE_USER);
        }

        Execution oldExecution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                command.getExecutionAggregateId(), unitOfWork);
        Execution newExecution = executionFactory.createExecutionCopy(oldExecution);

        newExecution.addStudent(new ExecutionStudent(userDto.getAggregateId(), userDto.getName(),
                userDto.getUsername(), userDto.getVersion(), userDto.isActive()));

        unitOfWorkService.registerChanged(newExecution, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void disenrollStudent(DisenrollStudentCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer executionAggregateId = command.getExecutionAggregateId();
        Integer userAggregateId = command.getUserAggregateId();
        Execution oldExecution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                executionAggregateId, unitOfWork);
        Execution newExecution = executionFactory.createExecutionCopy(oldExecution);

        newExecution.removeStudent(userAggregateId);

        unitOfWorkService.registerChanged(newExecution, unitOfWork);
        unitOfWorkService.registerEvent(
                new DisenrollStudentFromCourseExecutionEvent(executionAggregateId, userAggregateId), unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void deleteExecution(DeleteExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer executionAggregateId = command.getExecutionAggregateId();
        Execution oldExecution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                executionAggregateId, unitOfWork);
        Execution newExecution = executionFactory.createExecutionCopy(oldExecution);

        newExecution.setStudents(new ArrayList<>());
        newExecution.remove();

        unitOfWorkService.registerChanged(newExecution, unitOfWork);
        unitOfWorkService.registerEvent(new DeleteCourseExecutionEvent(executionAggregateId), unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void setStudentActive(Integer executionAggregateId, Integer userAggregateId, Boolean active,
                                 Long userVersion, UnitOfWork unitOfWork) {
        Execution oldExecution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                executionAggregateId, unitOfWork);
        Execution newExecution = executionFactory.createExecutionCopy(oldExecution);

        ExecutionStudent student = findStudent(newExecution, userAggregateId);
        if (student == null) {
            return;
        }
        if (student.getUserVersion() != null && student.getUserVersion() >= userVersion) {
            return;   // stale or replayed event
        }
        student.setActive(active);
        student.setUserVersion(userVersion);

        unitOfWorkService.registerChanged(newExecution, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void setStudentName(Integer executionAggregateId, Integer userAggregateId, String userName,
                               Long userVersion, UnitOfWork unitOfWork) {
        Execution oldExecution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                executionAggregateId, unitOfWork);
        Execution newExecution = executionFactory.createExecutionCopy(oldExecution);

        ExecutionStudent student = findStudent(newExecution, userAggregateId);
        if (student == null) {
            return;
        }
        if (student.getUserVersion() != null && student.getUserVersion() >= userVersion) {
            return;   // stale or replayed event
        }
        student.setUserName(userName);
        student.setUserVersion(userVersion);

        unitOfWorkService.registerChanged(newExecution, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void anonymizeStudent(Integer executionAggregateId, Integer userAggregateId, String userName,
                                 String userUsername, Long userVersion, UnitOfWork unitOfWork) {
        Execution oldExecution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                executionAggregateId, unitOfWork);
        Execution newExecution = executionFactory.createExecutionCopy(oldExecution);

        ExecutionStudent student = findStudent(newExecution, userAggregateId);
        if (student == null) {
            return;
        }
        if (student.getUserVersion() != null && student.getUserVersion() >= userVersion) {
            return;   // stale or replayed event
        }
        student.setUserName(userName);
        student.setUserUsername(userUsername);
        student.setUserVersion(userVersion);

        unitOfWorkService.registerChanged(newExecution, unitOfWork);
    }

    // Distinct from disenrollStudent: dropping a student because the User was deleted must not
    // publish DisenrollStudentFromCourseExecutionEvent, whose spec trigger is the DisenrollStudent
    // operation.
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeDeletedStudent(Integer executionAggregateId, Integer userAggregateId, UnitOfWork unitOfWork) {
        Execution oldExecution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                executionAggregateId, unitOfWork);
        Execution newExecution = executionFactory.createExecutionCopy(oldExecution);

        if (findStudent(newExecution, userAggregateId) == null) {
            return;
        }
        newExecution.removeStudent(userAggregateId);

        unitOfWorkService.registerChanged(newExecution, unitOfWork);
    }

    private static ExecutionStudent findStudent(Execution execution, Integer userAggregateId) {
        return execution.getStudents().stream()
                .filter(student -> userAggregateId.equals(student.getUserAggregateId()))
                .findFirst()
                .orElse(null);
    }

    private void checkNoDuplicateCourseExecution(String acronym, String academicTerm, UnitOfWork unitOfWork) {
        for (Integer executionAggregateId : executionCustomRepository.findAllExecutionIds()) {
            Execution existing = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                    executionAggregateId, unitOfWork);
            if (existing.getAcronym().equals(acronym) && existing.getAcademicTerm().equals(academicTerm)) {
                throw new QuizzesFull2Exception(QuizzesFull2ErrorMessage.NO_DUPLICATE_COURSE_EXECUTION);
            }
        }
    }
}
