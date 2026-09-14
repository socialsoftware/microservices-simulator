package pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.tournament.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.utils.DateHandler;
import pt.ulisboa.tecnico.socialsoftware.quizzes.commands.tournament.*;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.exception.QuizzesErrorMessage;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.exception.QuizzesException;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.execution.aggregate.CourseExecutionDto;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.quiz.aggregate.QuizDto;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.topic.aggregate.TopicDto;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.tournament.aggregate.*;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.user.aggregate.UserDto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.exception.QuizzesErrorMessage.*;

@Service
public class TournamentService {
    private static final Logger logger = LoggerFactory.getLogger(TournamentService.class);

    @Autowired
    private AggregateIdGeneratorService aggregateIdGeneratorService;

    private final UnitOfWorkService<UnitOfWork> unitOfWorkService;

    private final TournamentCustomRepository tournamentRepository;

    @Autowired
    private TournamentFactory tournamentFactory;

    public TournamentService(UnitOfWorkService unitOfWorkService, TournamentCustomRepository tournamentRepository) {
        this.unitOfWorkService = unitOfWorkService;
        this.tournamentRepository = tournamentRepository;
    }

    // intended for requests from external functionalities
    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TournamentDto getTournamentById(GetTournamentByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return tournamentFactory.createTournamentDto((Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(command.getAggregateId(), unitOfWork));
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TournamentDto createTournament(CreateTournamentCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();

        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();

        Tournament tournament = tournamentFactory.createTournament(aggregateId, command.getTournamentDto(),
                command.getCreatorDto(), command.getCourseExecutionDto(), command.getTopicDtos(),
                command.getQuizDto()); /* should the skeleton creation be part of the functionality?? */

        unitOfWorkService.registerChanged(tournament, unitOfWork);
        return tournamentFactory.createTournamentDto(tournament);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void addParticipant(AddParticipantCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer tournamentAggregateId = command.getTournamentAggregateId();
        TournamentParticipant tournamentParticipant = new TournamentParticipant(command.getUserDto());
        if (tournamentParticipant.getParticipantName().equals("ANONYMOUS") || tournamentParticipant.getParticipantUsername().equals("ANONYMOUS")) {
            throw new QuizzesException(QuizzesErrorMessage.USER_IS_ANONYMOUS, tournamentParticipant.getParticipantAggregateId());
        }
        Tournament oldTournament = (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(tournamentAggregateId, unitOfWork);

        Tournament newTournament = tournamentFactory.createTournamentFromExisting(oldTournament);

        logger.info("Adding participant {} to tournament {}", tournamentParticipant.getParticipantName(), tournamentAggregateId);

        newTournament.addParticipant(tournamentParticipant);

        unitOfWorkService.registerChanged(newTournament, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TournamentDto updateTournament(UpdateTournamentCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        TournamentDto tournamentDto = command.getTournamentDto();
        Set<TopicDto> topicDtos = command.getTopicDtos();
        Tournament oldTournament = (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(tournamentDto.getAggregateId(), unitOfWork);
        Tournament newTournament = tournamentFactory.createTournamentFromExisting(oldTournament);

        if (tournamentDto.getStartTime() != null ) {
            newTournament.setStartTime(DateHandler.toLocalDateTime(tournamentDto.getStartTime()));
        }

        if (tournamentDto.getEndTime() != null ) {
            newTournament.setEndTime(DateHandler.toLocalDateTime(tournamentDto.getEndTime()));
        }

        if (tournamentDto.getNumberOfQuestions() != null ) {
            newTournament.setNumberOfQuestions(tournamentDto.getNumberOfQuestions());
        }

        if (topicDtos != null && !topicDtos.isEmpty() ) {
            Set<TournamentTopic> tournamentTopics = topicDtos.stream()
                    .map(TournamentTopic::new)
                    .collect(Collectors.toSet());
            newTournament.setTournamentTopics(tournamentTopics);
        }

        unitOfWorkService.registerChanged(newTournament, unitOfWork);

        return tournamentFactory.createTournamentDto(newTournament);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<TournamentDto> getTournamentsByCourseExecutionId(GetTournamentsByCourseExecutionIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return tournamentRepository.findAllRelevantTournamentIds(command.getExecutionAggregateId()).stream()
                .map(aggregateId -> (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(aggregateId, unitOfWork))
                .map(TournamentDto::new)
                .collect(Collectors.toList());

    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<TournamentDto> getOpenedTournamentsForCourseExecution(GetOpenedTournamentsForCourseExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        LocalDateTime now = DateHandler.now();
        return tournamentRepository.findAllRelevantTournamentIds(command.getExecutionAggregateId()).stream()
                .map(aggregateId -> (Tournament) unitOfWorkService.aggregateLoad(aggregateId, unitOfWork))
                .filter(t -> now.isBefore(t.getEndTime()))
                .filter(t -> !t.isCancelled())
                .map(tournament -> (Tournament) unitOfWorkService.registerRead(tournament, unitOfWork))
                .map(TournamentDto::new)
                .collect(Collectors.toList());
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<TournamentDto> getClosedTournamentsForCourseExecution(GetClosedTournamentsForCourseExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        LocalDateTime now = DateHandler.now();
        return tournamentRepository.findAllRelevantTournamentIds(command.getExecutionAggregateId()).stream()
                .map(aggregateId -> (Tournament) unitOfWorkService.aggregateLoad(aggregateId, unitOfWork))
                .filter(t -> now.isAfter(t.getEndTime()))
                .filter(t -> !t.isCancelled())
                .map(tournament -> (Tournament) unitOfWorkService.registerRead(tournament, unitOfWork))
                .map(TournamentDto::new)
                .collect(Collectors.toList());
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void leaveTournament(LeaveTournamentCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer tournamentAggregateId = command.getTournamentAggregateId();
        Integer userAggregateId = command.getUserAggregateId();
        Tournament oldTournament = (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(tournamentAggregateId, unitOfWork);
        Tournament newTournament = tournamentFactory.createTournamentFromExisting(oldTournament);
        TournamentParticipant participantToRemove = newTournament.findParticipant(userAggregateId);
        if (participantToRemove == null) {
            throw new QuizzesException(TOURNAMENT_PARTICIPANT_NOT_FOUND, userAggregateId, tournamentAggregateId);
        }
        newTournament.removeParticipant(participantToRemove);
        unitOfWorkService.registerChanged(newTournament, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void solveQuiz(SolveQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer tournamentAggregateId = command.getTournamentAggregateId();
        Integer userAggregateId = command.getUserAggregateId();
        Tournament oldTournament = (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(tournamentAggregateId, unitOfWork);
        Tournament newTournament = tournamentFactory.createTournamentFromExisting(oldTournament);
        TournamentParticipant participant = newTournament.findParticipant(userAggregateId);
        if (participant == null) {
            throw new QuizzesException(TOURNAMENT_PARTICIPANT_NOT_FOUND, userAggregateId, tournamentAggregateId);
        }
        participant.answerQuiz();
        unitOfWorkService.registerChanged(newTournament, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void cancelTournament(CancelTournamentCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Tournament oldTournament = (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(command.getTournamentAggregateId(), unitOfWork);
        Tournament newTournament = tournamentFactory.createTournamentFromExisting(oldTournament);
        newTournament.cancel();
        unitOfWorkService.registerChanged(newTournament, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeTournament(RemoveTournamentCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Tournament oldTournament = (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(command.getTournamentAggregateId(), unitOfWork);
        Tournament newTournament = tournamentFactory.createTournamentFromExisting(oldTournament);
        newTournament.remove();
        unitOfWorkService.registerChanged(newTournament, unitOfWork);
    }


    /******************************************* EVENT PROCESSING SERVICES ********************************************/

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TournamentDto anonymizeUser(AnonymizeUserCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer executionAggregateId = command.getExecutionAggregateId();
        Integer userAggregateId = command.getUserAggregateId();
        String name = command.getName();
        String username = command.getUsername();
        Long eventVersion = command.getEventVersion();
        Tournament oldTournament = (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(command.getTournamentAggregateId(), unitOfWork);
        Tournament newTournament = tournamentFactory.createTournamentFromExisting(oldTournament);

        if (!newTournament.getTournamentCourseExecution().getCourseExecutionAggregateId().equals(executionAggregateId)) {
            return null;
        }

        if (newTournament.getTournamentCreator().getCreatorAggregateId().equals(userAggregateId)) {
            newTournament.getTournamentCreator().setCreatorName(name);
            newTournament.getTournamentCreator().setCreatorUsername(username);
            newTournament.getTournamentCourseExecution().setCourseExecutionVersion(eventVersion);
            newTournament.setState(Aggregate.AggregateState.INACTIVE);
            unitOfWorkService.registerChanged(newTournament, unitOfWork);
        }

        for (TournamentParticipant tp : newTournament.getTournamentParticipants()) {
            if (tp.getParticipantAggregateId().equals(userAggregateId)) {
                tp.setParticipantName(name);
                tp.setParticipantUsername(username);
                newTournament.getTournamentCourseExecution().setCourseExecutionVersion(eventVersion);
                unitOfWorkService.registerChanged(newTournament, unitOfWork);
            }
        }
        return new TournamentDto(newTournament);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TournamentDto removeCourseExecution(RemoveCourseExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Long eventVersion = command.getEventVersion();
        Tournament oldTournament = (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(command.getTournamentAggregateId(), unitOfWork);
        if (oldTournament.getTournamentCourseExecution() != null && oldTournament.getTournamentCourseExecution().getCourseExecutionVersion() >= eventVersion) {
            return null;
        }

        Tournament newTournament = tournamentFactory.createTournamentFromExisting(oldTournament);
        if (newTournament.getTournamentCourseExecution().getCourseExecutionAggregateId().equals(command.getCourseExecutionId())) {
            newTournament.setState(Aggregate.AggregateState.INACTIVE);
            unitOfWorkService.registerChanged(newTournament, unitOfWork);
        }
        return new TournamentDto(newTournament);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TournamentDto removeUser(RemoveUserCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer userAggregateId = command.getUserAggregateId();
        Long eventVersion = command.getEventVersion();
        Tournament oldTournament = (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(command.getTournamentAggregateId(), unitOfWork);

        Tournament newTournament = tournamentFactory.createTournamentFromExisting(oldTournament);
        if (newTournament.getTournamentCreator().getCreatorAggregateId().equals(userAggregateId)) {
            newTournament.getTournamentCreator().setCreatorState(Aggregate.AggregateState.INACTIVE);
            newTournament.setState(Aggregate.AggregateState.INACTIVE);
            newTournament.getTournamentCourseExecution().setCourseExecutionVersion(eventVersion);
            unitOfWorkService.registerChanged(newTournament, unitOfWork);
        }

        TournamentParticipant tournamentParticipant  = newTournament.findParticipant(userAggregateId);
        if (tournamentParticipant != null) {
            tournamentParticipant.setState(Aggregate.AggregateState.DELETED);
            newTournament.getTournamentCourseExecution().setCourseExecutionVersion(eventVersion);
            //tournamentParticipant.setVersion(eventVersion);
            unitOfWorkService.registerChanged(newTournament, unitOfWork);
        }
        return new TournamentDto(newTournament);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TournamentDto updateTopic(UpdateTopicCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer tournamentAggregateId = command.getTournamentAggregateId();
        Integer topicAggregateId = command.getTopicAggregateId();
        Tournament oldTournament = (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(tournamentAggregateId, unitOfWork);
        Tournament newTournament = tournamentFactory.createTournamentFromExisting(oldTournament);
        TournamentTopic topic = newTournament.findTopic(topicAggregateId);
        if (topic == null) {
            throw new QuizzesException(TOURNAMENT_TOPIC_NOT_FOUND, topicAggregateId, tournamentAggregateId);
        }
        topic.setTopicName(command.getTopicName());
        topic.setTopicVersion(command.getEventVersion());
        unitOfWorkService.registerChanged(newTournament, unitOfWork);

        return new TournamentDto(newTournament);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TournamentDto removeTopic(RemoveTopicCommand command) {
//        Tournament oldTournament = (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(tournamentAggregateId, unitOfWork);
//        TournamentTopic oldTopic = oldTournament.findTopic(topicAggregateId);
//        if (oldTopic != null && oldTopic.getTopicVersion() >= eventVersion) {
//            return null;
//        }
//        Tournament newTournament = tournamentFactory.createTournamentFromExisting(oldTournament);
//        TournamentTopic tournamentTopic  = newTournament.findTopic(topicAggregateId);
//        if (tournamentTopic == null) {
//            throw new QuizzesException(TOURNAMENT_TOPIC_NOT_FOUND, topicAggregateId, tournamentAggregateId);
//        }
//        newTournament.removeTopic(tournamentTopic);
//        QuizDto quizDto = new QuizDto();
//        quizDto.setAggregateId(newTournament.getTournamentQuiz().getQuizAggregateId());
//        quizDto.setAvailableDate(newTournament.getStartTime().toString());
//        quizDto.setConclusionDate(newTournament.getEndTime().toString());
//        quizDto.setResultsDate(newTournament.getEndTime().toString());
//        try {
//            quizService.updateGeneratedQuiz(quizDto, newTournament.getTournamentTopics().stream().filter(t -> t.getState() == Aggregate.AggregateState.ACTIVE).map(TournamentTopic::getTopicAggregateId).collect(Collectors.toSet()), newTournament.getNumberOfQuestions(), unitOfWork);
//        } catch (QuizzesException e) {
//            newTournament.setState(Aggregate.AggregateState.INACTIVE);
//        }
//
//        unitOfWorkService.registerChanged(newTournament, unitOfWork);
//        return new TournamentDto(newTournament);
        return null;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TournamentDto updateParticipantAnswer(UpdateParticipantAnswerCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer tournamentAggregateId = command.getTournamentAggregateId();
        Integer studentAggregateId = command.getStudentAggregateId();
        Integer quizAnswerAggregateId = command.getQuizAnswerAggregateId();
        boolean isCorrect = command.isCorrect();
        Long eventVersion = command.getEventVersion();
        Tournament oldTournament = (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(tournamentAggregateId, unitOfWork);
        TournamentParticipant oldParticipant = oldTournament.findParticipant(studentAggregateId);
        if (oldParticipant != null && oldParticipant.getParticipantAnswer().getQuizAnswerVersion() >= eventVersion) {
            return null;
        }
        Tournament newTournament = tournamentFactory.createTournamentFromExisting(oldTournament);
        TournamentParticipant tournamentParticipant = newTournament.findParticipant(studentAggregateId);
        if (tournamentParticipant == null) {
            throw new QuizzesException(TOURNAMENT_PARTICIPANT_NOT_FOUND, studentAggregateId, tournamentAggregateId);
        }
        /*
            AFTER_END
                now > this.endTime => p: this.participant | final p.answer
            IS_CANCELED
                this.canceled => final this.startTime && final this.endTime && final this.numberOfQuestions && final this.tournamentTopics && final this.participants && p: this.participant | final p.answer
        */
        if (oldTournament != null) {
            if ((oldTournament.getStartTime() != null && DateHandler.now().isAfter(oldTournament.getStartTime())) || oldTournament.isCancelled()) {
                throw new QuizzesException(CANNOT_UPDATE_TOURNAMENT, oldTournament.getAggregateId());
            }
        }
        tournamentParticipant.updateAnswerWithQuestion(quizAnswerAggregateId, quizAnswerAggregateId, isCorrect, eventVersion);
        unitOfWorkService.registerChanged(newTournament, unitOfWork);
        return new TournamentDto(newTournament);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TournamentDto invalidateQuiz(InvalidateQuizCommand command) {
//        Tournament oldTournament = (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(tournamentAggregateId, unitOfWork);
//        Tournament newTournament = tournamentFactory.createTournamentFromExisting(oldTournament);
//        List<Integer> topicsIds = newTournament.getTournamentTopics().stream().map(TournamentTopic::getTopicAggregateId).collect(Collectors.toList());
//
//        QuizDto quizDto = new QuizDto();
//        quizDto.setAvailableDate(newTournament.getStartTime().toString());
//        quizDto.setConclusionDate(newTournament.getEndTime().toString());
//        quizDto.setResultsDate(newTournament.getEndTime().toString());
//
//        QuizDto quizDto1 = null;
//        try {
//            quizDto1 = quizService.generateQuiz(newTournament.getTournamentCourseExecution().getCourseExecutionAggregateId(), quizDto, new ArrayList<>(), newTournament.getNumberOfQuestions(), unitOfWork); // TODO - empty questionDtos
//        } catch (QuizzesException e) {
//            newTournament.setState(Aggregate.AggregateState.INACTIVE);
//        }
//
//        if (quizDto1 != null) {
//            newTournament.getTournamentQuiz().setQuizAggregateId(quizDto1.getAggregateId());
//            newTournament.getTournamentQuiz().setQuizVersion(quizDto1.getVersion());
//            unitOfWorkService.registerChanged(newTournament, unitOfWork);
//        }
//
//        return new TournamentDto(newTournament);
        return null;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateUserName(UpdateUserNameCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer executionAggregateId = command.getExecutionAggregateId();
        Long eventVersion = command.getEventVersion();
        Integer userAggregateId = command.getUserAggregateId();
        String name = command.getName();
        boolean changes = false;
        Tournament oldTournament = (Tournament) unitOfWorkService.aggregateLoadAndRegisterRead(command.getTournamentAggregateId(), unitOfWork);
        Tournament newTournament = tournamentFactory.createTournamentFromExisting(oldTournament);

        if (!newTournament.getTournamentCourseExecution().getCourseExecutionAggregateId().equals(executionAggregateId)) {
            return;
        }

        if (newTournament.getTournamentCreator().getCreatorAggregateId().equals(userAggregateId)) {
            newTournament.getTournamentCreator().setCreatorName(name);
            newTournament.getTournamentCourseExecution().setCourseExecutionVersion(eventVersion);
            changes = true;
        }

        for (TournamentParticipant tp : newTournament.getTournamentParticipants()) {
            if (tp.getParticipantAggregateId().equals(userAggregateId)) {
                tp.setParticipantName(name);
                newTournament.getTournamentCourseExecution().setCourseExecutionVersion(eventVersion);
                changes = true;
            }
        }
        if (changes) {
            unitOfWorkService.registerChanged(newTournament, unitOfWork);
        }
    }
}

