package pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.execution.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.aggregate.GenericSagaState;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.aggregate.SagaAggregate;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.execution.*;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DeleteCourseExecutionEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DisenrollStudentFromCourseExecutionEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.exception.QuizzesFullException;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.execution.aggregate.Execution;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.execution.aggregate.ExecutionCourse;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.execution.aggregate.ExecutionCustomRepository;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.execution.aggregate.ExecutionDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.execution.aggregate.ExecutionFactory;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.execution.aggregate.ExecutionStudent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.execution.aggregate.ExecutionStudentDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.user.aggregate.UserDto;

import static pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.exception.QuizzesFullErrorMessage.COURSE_EXECUTION_STUDENT_NOT_FOUND;
import static pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.exception.QuizzesFullErrorMessage.INACTIVE_USER;
import static pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.exception.QuizzesFullErrorMessage.NO_DUPLICATE_COURSE_EXECUTION;

@Service
public class ExecutionService {

    @Autowired
    private AggregateIdGeneratorService aggregateIdGeneratorService;

    @Autowired
    private ExecutionFactory executionFactory;

    private final UnitOfWorkService<UnitOfWork> unitOfWorkService;
    private final ExecutionCustomRepository executionRepository;

    public ExecutionService(UnitOfWorkService unitOfWorkService, ExecutionCustomRepository executionRepository) {
        this.unitOfWorkService = unitOfWorkService;
        this.executionRepository = executionRepository;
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
    public ExecutionDto createExecution(CreateExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        String acronym = command.getAcronym();
        String academicTerm = command.getAcademicTerm();
        ExecutionCourse executionCourse = command.getExecutionCourse();
        // [P3] NO_DUPLICATE_COURSE_EXECUTION
        for (Integer id : executionRepository.findExecutionIdsOfAllNonDeleted()) {
            Execution existing = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(id, unitOfWork);
            if (existing.getAcronym().equals(acronym) && existing.getAcademicTerm().equals(academicTerm)) {
                throw new QuizzesFullException(NO_DUPLICATE_COURSE_EXECUTION, acronym, academicTerm);
            }
        }
        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();
        Execution execution = executionFactory.createExecution(aggregateId, acronym, academicTerm, executionCourse);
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
    public void deleteExecution(DeleteExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer executionAggregateId = command.getExecutionAggregateId();
        Execution oldExecution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                executionAggregateId, unitOfWork);
        // Copy-on-write: avoids JPA auto-flush of managed entity before abort queries
        Execution newExecution = executionFactory.createExecutionCopy(oldExecution);
        newExecution.remove();
        unitOfWorkService.registerChanged(newExecution, unitOfWork);
        unitOfWorkService.registerEvent(new DeleteCourseExecutionEvent(executionAggregateId), unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void enrollStudentInExecution(EnrollStudentInExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        UserDto userDto = command.getUserDto();
        // [P3] INACTIVE_USER guard
        if (!userDto.isActive()) {
            throw new QuizzesFullException(INACTIVE_USER, userDto.getAggregateId());
        }
        Execution oldExecution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                command.getExecutionAggregateId(), unitOfWork);
        Execution newExecution = executionFactory.createExecutionCopy(oldExecution);
        newExecution.addStudent(new ExecutionStudent(userDto));
        unitOfWorkService.registerChanged(newExecution, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void disenrollStudent(DisenrollStudentFromExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer executionAggregateId = command.getExecutionAggregateId();
        Integer userId = command.getUserId();
        Execution oldExecution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                executionAggregateId, unitOfWork);
        Execution newExecution = executionFactory.createExecutionCopy(oldExecution);
        newExecution.getStudents().stream()
                .filter(s -> s.getUserAggregateId().equals(userId))
                .findFirst()
                .ifPresent(newExecution::removeStudent);
        unitOfWorkService.registerChanged(newExecution, unitOfWork);
        unitOfWorkService.registerEvent(
                new DisenrollStudentFromCourseExecutionEvent(executionAggregateId, userId), unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateStudentNameInExecution(UpdateStudentNameInExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer userId = command.getUserId();
        String name = command.getName();
        Execution oldExecution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                command.getExecutionAggregateId(), unitOfWork);
        Execution newExecution = executionFactory.createExecutionCopy(oldExecution);
        newExecution.getStudents().stream()
                .filter(s -> s.getUserAggregateId().equals(userId))
                .findFirst()
                .ifPresent(s -> s.setUserName(name));
        unitOfWorkService.registerChanged(newExecution, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void anonymizeStudentInExecution(AnonymizeStudentInExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer userId = command.getUserId();
        Execution oldExecution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                command.getExecutionAggregateId(), unitOfWork);
        Execution newExecution = executionFactory.createExecutionCopy(oldExecution);
        newExecution.getStudents().stream()
                .filter(s -> s.getUserAggregateId().equals(userId))
                .findFirst()
                .ifPresent(s -> {
                    s.setUserName("ANONYMOUS");
                    s.setUserUsername("ANONYMOUS");
                    s.setActive(false);
                });
        unitOfWorkService.registerChanged(newExecution, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeStudentFromExecutionByEvent(Integer executionAggregateId, Integer userId, UnitOfWork unitOfWork) {
        Execution oldExecution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                executionAggregateId, unitOfWork);
        if (!GenericSagaState.NOT_IN_SAGA.equals(((SagaAggregate) oldExecution).getSagaState())) {
            return;
        }
        Execution newExecution = executionFactory.createExecutionCopy(oldExecution);
        newExecution.getStudents().stream()
                .filter(s -> s.getUserAggregateId().equals(userId))
                .findFirst()
                .ifPresent(newExecution::removeStudent);
        unitOfWorkService.registerChanged(newExecution, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public ExecutionStudentDto getStudentByExecutionIdAndUserId(GetStudentByExecutionIdAndUserIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer userId = command.getUserId();
        Execution execution = (Execution) unitOfWorkService.aggregateLoadAndRegisterRead(
                command.getExecutionAggregateId(), unitOfWork);
        return execution.getStudents().stream()
                .filter(s -> s.getUserAggregateId().equals(userId))
                .findFirst()
                .map(ExecutionStudentDto::new)
                .orElseThrow(() -> new QuizzesFullException(COURSE_EXECUTION_STUDENT_NOT_FOUND));
    }
}
