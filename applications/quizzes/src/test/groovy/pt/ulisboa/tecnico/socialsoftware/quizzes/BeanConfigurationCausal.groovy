package pt.ulisboa.tecnico.socialsoftware.quizzes

import com.fasterxml.jackson.databind.ObjectMapper
import io.github.resilience4j.retry.RetryRegistry
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.ApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.PropertySource
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService
import pt.ulisboa.tecnico.socialsoftware.ms.impairment.ImpairmentService
import pt.ulisboa.tecnico.socialsoftware.ms.impairment.ImpairmentHandler
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.MessagingObjectMapperProvider
import org.springframework.beans.factory.ObjectProvider
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandDispatcher
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandHandlerDecorator
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandHandlerRegistry
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandProcessor
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.local.LocalCommandGateway
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.local.LocalCommandService
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventHandlerRegistry
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventPoller
import pt.ulisboa.tecnico.socialsoftware.ms.monitoring.ReportService
import pt.ulisboa.tecnico.socialsoftware.ms.impairment.CapacityManager
import pt.ulisboa.tecnico.socialsoftware.ms.impairment.NetworkManager
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventService
import pt.ulisboa.tecnico.socialsoftware.ms.notification.SubscriberAggregateReader
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.causal.messaging.CausalCommandHandler
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.causal.unitOfWork.CausalUnitOfWorkService
import pt.ulisboa.tecnico.socialsoftware.ms.versioning.CentralizedVersionService
import pt.ulisboa.tecnico.socialsoftware.ms.versioning.IVersionService
import pt.ulisboa.tecnico.socialsoftware.ms.versioning.VersionServiceClient
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.answer.aggregate.causal.factories.CausalQuizAnswerFactory
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.answer.aggregate.causal.repositories.QuizAnswerCustomRepositoryTCC
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.answer.coordination.functionalities.QuizAnswerFunctionalities
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.answer.service.QuizAnswerService
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.course.aggregate.causal.factories.CausalCourseFactory
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.course.aggregate.causal.repositories.CourseCustomRepositoryTCC
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.course.service.CourseService
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.execution.aggregate.CourseExecutionRepository
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.execution.aggregate.causal.factories.CausalCourseExecutionFactory
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.execution.aggregate.causal.repositories.CourseExecutionCustomRepositoryTCC
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.execution.coordination.functionalities.ExecutionFunctionalities
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.execution.service.ExecutionService
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.question.aggregate.QuestionRepository
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.question.aggregate.causal.factories.CausalQuestionFactory
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.question.coordination.functionalities.QuestionFunctionalities
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.question.service.QuestionService
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.quiz.aggregate.QuizRepository
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.quiz.aggregate.causal.factories.CausalQuizFactory
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.quiz.coordination.functionalities.QuizFunctionalities
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.quiz.service.QuizService
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.topic.aggregate.TopicRepository
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.topic.aggregate.causal.factories.CausalTopicFactory
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.topic.coordination.functionalities.TopicFunctionalities
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.topic.service.TopicService
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.tournament.aggregate.causal.factories.CausalTournamentFactory
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.tournament.aggregate.causal.repositories.TournamentCustomRepositoryTCC
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.tournament.coordination.functionalities.TournamentFunctionalities
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.tournament.service.TournamentService
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.user.aggregate.UserRepository
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.user.aggregate.causal.factories.CausalUserFactory
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.user.coordination.functionalities.UserFunctionalities
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.user.service.UserService

@TestConfiguration
@PropertySource("classpath:application-test.properties")
class BeanConfigurationCausal {
    @Bean
    AggregateIdGeneratorService aggregateIdGeneratorService() {
        return new AggregateIdGeneratorService()
    }

    @Bean
    IVersionService versionService(LocalCommandGateway commandGateway) {
        return new VersionServiceClient(commandGateway)
    }

    @Bean
    CentralizedVersionService centralizedVersionService() {
        return new CentralizedVersionService()
    }

    @Bean
    EventService eventService() {
        return new EventService()
    }

    @Bean
    EventHandlerRegistry eventHandlerRegistry(ApplicationContext applicationContext) {
        return new EventHandlerRegistry(applicationContext)
    }

    @Bean
    SubscriberAggregateReader subscriberAggregateReader() {
        return new SubscriberAggregateReader()
    }

    @Bean
    EventPoller eventPoller(EventHandlerRegistry eventHandlerRegistry, SubscriberAggregateReader subscriberAggregateReader, EventService eventService) {
        return new EventPoller(eventHandlerRegistry, subscriberAggregateReader, eventService)
    }

    @Bean
    CausalUnitOfWorkService unitOfWorkService() {
        return new CausalUnitOfWorkService()
    }

    @Bean
    ExecutionFunctionalities executionFunctionalities() {
        return new ExecutionFunctionalities()
    }

    @Bean
    UserFunctionalities userFunctionalities() {
        return new UserFunctionalities()
    }

    @Bean
    TopicFunctionalities topicFunctionalities() {
        return new TopicFunctionalities()
    }

    @Bean
    QuestionFunctionalities questionFunctionalities() {
        return new QuestionFunctionalities()
    }

    @Bean
    QuizFunctionalities quizFunctionalities() {
        return new QuizFunctionalities()
    }

    @Bean
    QuizAnswerFunctionalities answerFunctionalities() {
        return new QuizAnswerFunctionalities()
    }

    @Bean
    TournamentFunctionalities tournamentFunctionalities() {
        return new TournamentFunctionalities()
    }

    @Bean
    CourseCustomRepositoryTCC courseCustomRepositoryTCC() {
        return new CourseCustomRepositoryTCC()
    }

    @Bean
    CourseExecutionCustomRepositoryTCC courseExecutionCustomRepositoryTCC() {
        return new CourseExecutionCustomRepositoryTCC()
    }

    @Bean
    TournamentCustomRepositoryTCC tournamentCustomRepositoryTCC() {
        return new TournamentCustomRepositoryTCC()
    }

    @Bean
    QuizAnswerCustomRepositoryTCC quizAnswerCustomRepositoryTCC() {
        return new QuizAnswerCustomRepositoryTCC()
    }

    @Bean
    CausalQuizAnswerFactory causalQuizAnswerFactory() {
        return new CausalQuizAnswerFactory()
    }

    @Bean
    CausalCourseFactory causalCourseFactory() {
        return new CausalCourseFactory()
    }

    @Bean
    CausalCourseExecutionFactory causalCourseExecutionFactory() {
        return new CausalCourseExecutionFactory()
    }

    @Bean
    CausalQuestionFactory causalQuestionFactory() {
        return new CausalQuestionFactory()
    }

    @Bean
    CausalQuizFactory causalQuizFactory() {
        return new CausalQuizFactory()
    }

    @Bean
    CausalTopicFactory causalTopicFactory() {
        return new CausalTopicFactory()
    }

    @Bean
    CausalTournamentFactory causalTournamentFactory() {
        return new CausalTournamentFactory()
    }

    @Bean
    CausalUserFactory causalUserFactory() {
        return new CausalUserFactory()
    }

    @Bean
    CourseService courseService(CausalUnitOfWorkService unitOfWorkService, CourseCustomRepositoryTCC courseRepository) {
        return new CourseService(unitOfWorkService, courseRepository)
    }

    @Bean
    QuizAnswerService answerService(CausalUnitOfWorkService unitOfWorkService, QuizAnswerCustomRepositoryTCC quizAnswerRepository) {
        return new QuizAnswerService(unitOfWorkService, quizAnswerRepository)
    }

    @Bean
    TournamentService tournamentService(CausalUnitOfWorkService unitOfWorkService, TournamentCustomRepositoryTCC tournamentRepository) {
        return new TournamentService(unitOfWorkService, tournamentRepository)
    }

    @Bean
    ExecutionService executionService(CausalUnitOfWorkService unitOfWorkService, CourseExecutionRepository courseExecutionRepository, CourseExecutionCustomRepositoryTCC courseExecutionCustomRepository) {
        return new ExecutionService(unitOfWorkService, courseExecutionRepository, courseExecutionCustomRepository)
    }

    @Bean
    UserService userService(CausalUnitOfWorkService unitOfWorkService, UserRepository userRepository) {
        return new UserService(unitOfWorkService, userRepository)
    }

    @Bean
    TopicService topicService(CausalUnitOfWorkService unitOfWorkService, TopicRepository topicRepository) {
        return new TopicService(unitOfWorkService, topicRepository)
    }

    @Bean
    QuestionService questionService(CausalUnitOfWorkService unitOfWorkService, QuestionRepository questionRepository) {
        return new QuestionService(unitOfWorkService, questionRepository)
    }

    @Bean
    QuizService quizService(CausalUnitOfWorkService unitOfWorkService, QuizRepository quizRepository) {
        return new QuizService(unitOfWorkService, quizRepository)
    }

    @Bean(name = "ImpairmentReportService")
    ReportService impairmentReportService() {
        return new ReportService(null)
    }

    @Bean(name = "CapacityReportService")
    ReportService capacityReportService() {
        return new ReportService(null)
    }

    @Bean
    CapacityManager capacityManager() {
        return new CapacityManager()
    }
    
    @Bean
    NetworkManager networkManager(@Qualifier("ImpairmentReportService") ReportService impairmentReportService) {
        return new NetworkManager(impairmentReportService)
    }

    @Bean
    ImpairmentHandler impairmentHandler() {
        return new ImpairmentHandler()
    }

    @Bean
    ImpairmentService impairmentService() {
        return new ImpairmentService()
    }

    @Bean
    RetryRegistry retryRegistry() {
        return RetryRegistry.ofDefaults()
    }

    @Bean
    MessagingObjectMapperProvider messagingObjectMapperProvider() {
        return new MessagingObjectMapperProvider(new ObjectMapper().findAndRegisterModules())
    }

    @Bean
    LocalCommandService localCommandService(CommandProcessor commandProcessor, MessagingObjectMapperProvider mapperProvider) {
        return new LocalCommandService(commandProcessor, mapperProvider)
    }

    @Bean
    LocalCommandGateway commandGateway(ApplicationContext applicationContext, RetryRegistry registry, LocalCommandService localCommandService, MessagingObjectMapperProvider mapperProvider) {
        return new LocalCommandGateway(applicationContext, registry, localCommandService, mapperProvider)
    }

    // Command Handlers
    @Bean
    CausalCommandHandler causalCommandHandler() {
        return new CausalCommandHandler()
    }

    @Bean
    CommandHandlerRegistry commandHandlerRegistry(ApplicationContext applicationContext) {
        return new CommandHandlerRegistry(applicationContext)
    }

    @Bean
    CommandDispatcher commandDispatcher(CommandHandlerRegistry commandHandlerRegistry) {
        return new CommandDispatcher(commandHandlerRegistry)
    }

    @Bean
    CommandProcessor commandProcessor(CommandDispatcher commandDispatcher,
                                      ObjectProvider<CommandHandlerDecorator> decoratorProvider) {
        return new CommandProcessor(commandDispatcher, decoratorProvider)
    }
}
