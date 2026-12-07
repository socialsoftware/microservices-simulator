package pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.coordination.functionalities;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandGateway;
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventConsumer;
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.aggregate.GenericSagaState;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.aggregate.SagaAggregate;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.unitOfWork.SagaUnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.unitOfWork.SagaUnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.AnonymizeStudentEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.DeleteCourseExecutionEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.DeleteUserEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.DisenrollStudentFromCourseExecutionEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.InvalidateQuizEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.UpdateQuestionEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.UpdateStudentNameEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.aggregate.QuizAnswer;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.aggregate.QuizAnswerDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.coordination.sagas.AnswerQuestionFunctionalitySagas;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.coordination.sagas.ConcludeQuizFunctionalitySagas;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.coordination.sagas.CreateQuizAnswerFunctionalitySagas;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.coordination.sagas.GetQuizAnswerByIdFunctionalitySagas;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.coordination.sagas.GetQuizAnswerForStudentAndQuizFunctionalitySagas;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.service.QuizAnswerService;

@Service
@EventConsumer(QuizAnswer.class)
public class QuizAnswerFunctionalities {
    @Autowired
    private SagaUnitOfWorkService unitOfWorkService;
    @Autowired
    private CommandGateway commandGateway;
    @Autowired
    private QuizAnswerService quizAnswerService;

    public QuizAnswerDto getQuizAnswerById(Integer quizAnswerAggregateId) {
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("getQuizAnswerById");
        GetQuizAnswerByIdFunctionalitySagas saga = new GetQuizAnswerByIdFunctionalitySagas(
                unitOfWorkService, quizAnswerAggregateId, unitOfWork, commandGateway);
        saga.executeWorkflow(unitOfWork);
        return saga.getQuizAnswerDto();
    }

    public QuizAnswerDto getQuizAnswerForStudentAndQuiz(Integer userAggregateId, Integer quizAggregateId) {
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("getQuizAnswerForStudentAndQuiz");
        GetQuizAnswerForStudentAndQuizFunctionalitySagas saga = new GetQuizAnswerForStudentAndQuizFunctionalitySagas(
                unitOfWorkService, userAggregateId, quizAggregateId, unitOfWork, commandGateway);
        saga.executeWorkflow(unitOfWork);
        return saga.getQuizAnswerDto();
    }

    public QuizAnswerDto createQuizAnswer(Integer quizAggregateId, Integer userAggregateId,
                                          Integer executionAggregateId) {
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("createQuizAnswer");
        CreateQuizAnswerFunctionalitySagas saga = new CreateQuizAnswerFunctionalitySagas(
                unitOfWorkService, quizAggregateId, userAggregateId, executionAggregateId, unitOfWork,
                commandGateway);
        saga.executeWorkflow(unitOfWork);
        return saga.getQuizAnswerDto();
    }

    public void answerQuestion(Integer quizAnswerAggregateId, Integer questionAggregateId,
                               Integer optionSequenceChoice, Integer optionKey, Integer timeTaken) {
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("answerQuestion");
        AnswerQuestionFunctionalitySagas saga = new AnswerQuestionFunctionalitySagas(
                unitOfWorkService, quizAnswerAggregateId, questionAggregateId, optionSequenceChoice, optionKey,
                timeTaken, unitOfWork, commandGateway);
        saga.executeWorkflow(unitOfWork);
    }

    public void concludeQuiz(Integer quizAnswerAggregateId) {
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("concludeQuiz");
        ConcludeQuizFunctionalitySagas saga = new ConcludeQuizFunctionalitySagas(
                unitOfWorkService, quizAnswerAggregateId, unitOfWork, commandGateway);
        saga.executeWorkflow(unitOfWork);
    }

    @EventHandler
    public void setStudentNameByEvent(Integer quizAnswerAggregateId, UpdateStudentNameEvent event) {
        Integer userAggregateId = event.getStudentAggregateId();
        String userName = event.getUpdatedName();
        Long userVersion = event.getPublisherAggregateVersion();
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("setStudentNameByEvent");
        if (isInSaga(quizAnswerAggregateId, unitOfWork)) {
            return;
        }
        quizAnswerService.setStudentName(quizAnswerAggregateId, userAggregateId, userName, userVersion,
                unitOfWork);
        unitOfWorkService.commit(unitOfWork);
    }

    // The student snapshot caches no username, so anonymizing it is exactly the name replacement
    // setStudentName already performs.
    @EventHandler
    public void anonymizeStudentByEvent(Integer quizAnswerAggregateId, AnonymizeStudentEvent event) {
        Integer userAggregateId = event.getStudentAggregateId();
        String userName = event.getName();
        Long userVersion = event.getPublisherAggregateVersion();
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("anonymizeStudentByEvent");
        if (isInSaga(quizAnswerAggregateId, unitOfWork)) {
            return;
        }
        quizAnswerService.setStudentName(quizAnswerAggregateId, userAggregateId, userName, userVersion,
                unitOfWork);
        unitOfWorkService.commit(unitOfWork);
    }

    @EventHandler
    public void removeForDeletedStudentByEvent(Integer quizAnswerAggregateId, DeleteUserEvent event) {
        Integer userAggregateId = event.getUserAggregateId();
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("removeForDeletedStudentByEvent");
        if (isInSaga(quizAnswerAggregateId, unitOfWork)) {
            return;
        }
        quizAnswerService.removeForDeletedStudent(quizAnswerAggregateId, userAggregateId, unitOfWork);
        unitOfWorkService.commit(unitOfWork);
    }

    @EventHandler
    public void setQuestionVersionByEvent(Integer quizAnswerAggregateId, UpdateQuestionEvent event) {
        Integer questionAggregateId = event.getQuestionAggregateId();
        Long questionVersion = event.getPublisherAggregateVersion();
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("setQuestionVersionByEvent");
        if (isInSaga(quizAnswerAggregateId, unitOfWork)) {
            return;
        }
        quizAnswerService.setQuestionVersion(quizAnswerAggregateId, questionAggregateId, questionVersion,
                unitOfWork);
        unitOfWorkService.commit(unitOfWork);
    }

    @EventHandler
    public void removeForDeletedExecutionByEvent(Integer quizAnswerAggregateId, DeleteCourseExecutionEvent event) {
        Integer executionAggregateId = event.getExecutionAggregateId();
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("removeForDeletedExecutionByEvent");
        if (isInSaga(quizAnswerAggregateId, unitOfWork)) {
            return;
        }
        quizAnswerService.removeForDeletedExecution(quizAnswerAggregateId, executionAggregateId, unitOfWork);
        unitOfWorkService.commit(unitOfWork);
    }

    @EventHandler
    public void removeForDisenrolledStudentByEvent(Integer quizAnswerAggregateId,
                                                   DisenrollStudentFromCourseExecutionEvent event) {
        Integer executionAggregateId = event.getExecutionAggregateId();
        Integer userAggregateId = event.getStudentAggregateId();
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("removeForDisenrolledStudentByEvent");
        if (isInSaga(quizAnswerAggregateId, unitOfWork)) {
            return;
        }
        quizAnswerService.removeForDisenrolledStudent(quizAnswerAggregateId, executionAggregateId,
                userAggregateId, unitOfWork);
        unitOfWorkService.commit(unitOfWork);
    }

    @EventHandler
    public void removeForInvalidatedQuizByEvent(Integer quizAnswerAggregateId, InvalidateQuizEvent event) {
        Integer quizAggregateId = event.getQuizAggregateId();
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("removeForInvalidatedQuizByEvent");
        if (isInSaga(quizAnswerAggregateId, unitOfWork)) {
            return;
        }
        quizAnswerService.removeForInvalidatedQuiz(quizAnswerAggregateId, quizAggregateId, unitOfWork);
        unitOfWorkService.commit(unitOfWork);
    }

    // The guard belongs here rather than in the service methods, which the saga steps also call.
    private boolean isInSaga(Integer quizAnswerAggregateId, SagaUnitOfWork unitOfWork) {
        SagaAggregate quizAnswer = (SagaAggregate) unitOfWorkService.aggregateLoadAndRegisterRead(
                quizAnswerAggregateId, unitOfWork);
        return !GenericSagaState.NOT_IN_SAGA.equals(quizAnswer.getSagaState());
    }
}
