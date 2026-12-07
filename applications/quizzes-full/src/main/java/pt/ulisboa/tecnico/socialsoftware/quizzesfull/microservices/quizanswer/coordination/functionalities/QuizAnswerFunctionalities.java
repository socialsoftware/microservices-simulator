package pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quizanswer.coordination.functionalities;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandGateway;
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventConsumer;
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.unitOfWork.SagaUnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.unitOfWork.SagaUnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.AnonymizeStudentEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DeleteCourseExecutionEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DeleteUserEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DisenrollStudentFromCourseExecutionEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.InvalidateQuizEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.UpdateQuestionEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.UpdateStudentNameEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quizanswer.aggregate.QuizAnswer;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quizanswer.aggregate.QuizAnswerDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quizanswer.coordination.sagas.AnswerQuestionFunctionalitySagas;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quizanswer.coordination.sagas.ConcludeQuizFunctionalitySagas;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quizanswer.coordination.sagas.CreateQuizAnswerFunctionalitySagas;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quizanswer.coordination.sagas.GetQuizAnswerByQuizIdAndStudentIdFunctionalitySagas;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quizanswer.service.QuizAnswerService;

@Service
@EventConsumer(QuizAnswer.class)
public class QuizAnswerFunctionalities {

    @Autowired
    private SagaUnitOfWorkService unitOfWorkService;

    @Autowired
    private CommandGateway commandGateway;

    @Autowired
    private QuizAnswerService quizAnswerService;

    public QuizAnswerDto createQuizAnswer(Integer quizId, Integer userId) {
        String functionalityName = new Throwable().getStackTrace()[0].getMethodName();
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork(functionalityName);
        CreateQuizAnswerFunctionalitySagas saga = new CreateQuizAnswerFunctionalitySagas(
                unitOfWorkService, quizId, userId, unitOfWork, commandGateway);
        saga.executeWorkflow(unitOfWork);
        return saga.getCreatedQuizAnswerDto();
    }

    public void answerQuestion(Integer quizAnswerId, Integer questionId, Integer optionKey, Integer timeTaken) {
        String functionalityName = new Throwable().getStackTrace()[0].getMethodName();
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork(functionalityName);
        AnswerQuestionFunctionalitySagas saga = new AnswerQuestionFunctionalitySagas(
                unitOfWorkService, quizAnswerId, questionId, optionKey, timeTaken, unitOfWork, commandGateway);
        saga.executeWorkflow(unitOfWork);
    }

    public void concludeQuiz(Integer quizAnswerId) {
        String functionalityName = new Throwable().getStackTrace()[0].getMethodName();
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork(functionalityName);
        ConcludeQuizFunctionalitySagas saga = new ConcludeQuizFunctionalitySagas(
                unitOfWorkService, quizAnswerId, unitOfWork, commandGateway);
        saga.executeWorkflow(unitOfWork);
    }

    @EventHandler
    public void removeQuizAnswerByEvent(Integer quizAnswerId, DeleteUserEvent event) {
        removeQuizAnswerByEvent(quizAnswerId);
    }

    @EventHandler
    public void removeQuizAnswerByEvent(Integer quizAnswerId, DeleteCourseExecutionEvent event) {
        removeQuizAnswerByEvent(quizAnswerId);
    }

    @EventHandler
    public void removeQuizAnswerByEvent(Integer quizAnswerId, InvalidateQuizEvent event) {
        removeQuizAnswerByEvent(quizAnswerId);
    }

    public void removeQuizAnswerByEvent(Integer quizAnswerId) {
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("removeQuizAnswerByEvent");
        quizAnswerService.removeQuizAnswer(quizAnswerId, unitOfWork);
        unitOfWorkService.commit(unitOfWork);
    }

    @EventHandler
    public void removeQuizAnswerIfDisenrolledByEvent(Integer quizAnswerId, DisenrollStudentFromCourseExecutionEvent event) {
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("removeQuizAnswerIfDisenrolledByEvent");
        quizAnswerService.removeQuizAnswerIfUserMatches(quizAnswerId, event.getUserId(), unitOfWork);
        unitOfWorkService.commit(unitOfWork);
    }

    @EventHandler
    public void updateStudentNameByEvent(Integer quizAnswerId, UpdateStudentNameEvent event) {
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("updateStudentNameByEvent");
        quizAnswerService.updateStudentName(quizAnswerId, event.getUpdatedName(), unitOfWork);
        unitOfWorkService.commit(unitOfWork);
    }

    @EventHandler
    public void anonymizeStudentByEvent(Integer quizAnswerId, AnonymizeStudentEvent event) {
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("anonymizeStudentByEvent");
        quizAnswerService.anonymizeStudent(quizAnswerId, event.getName(), event.getUsername(), unitOfWork);
        unitOfWorkService.commit(unitOfWork);
    }

    @EventHandler
    public void updateQuestionVersionByEvent(Integer quizAnswerId, UpdateQuestionEvent event) {
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork("updateQuestionVersionByEvent");
        quizAnswerService.updateQuestionVersionInQuizAnswer(quizAnswerId, event.getPublisherAggregateId(),
                event.getPublisherAggregateVersion(), unitOfWork);
        unitOfWorkService.commit(unitOfWork);
    }

    public QuizAnswerDto getQuizAnswerByQuizIdAndStudentId(Integer quizId, Integer userId) {
        String functionalityName = new Throwable().getStackTrace()[0].getMethodName();
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork(functionalityName);
        GetQuizAnswerByQuizIdAndStudentIdFunctionalitySagas saga = new GetQuizAnswerByQuizIdAndStudentIdFunctionalitySagas(
                unitOfWorkService, quizId, userId, unitOfWork, commandGateway);
        saga.executeWorkflow(unitOfWork);
        return saga.getQuizAnswerDto();
    }
}
