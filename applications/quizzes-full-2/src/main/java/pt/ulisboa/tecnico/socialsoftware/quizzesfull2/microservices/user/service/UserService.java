package pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.user.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.user.ActivateUserCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.user.AnonymizeUserCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.user.CreateUserCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.user.DeleteUserCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.user.GetStudentsCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.user.GetTeachersCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.user.GetUserByIdCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.user.UpdateUserNameCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.ActivateUserEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.AnonymizeStudentEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.DeleteUserEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.UpdateStudentNameEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.domain.QuizzesFull2DomainConstants;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.user.aggregate.Role;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.user.aggregate.User;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.user.aggregate.UserCustomRepository;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.user.aggregate.UserDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.user.aggregate.UserFactory;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class UserService {
    private final UserCustomRepository userCustomRepository;
    private final UserFactory userFactory;
    private final UnitOfWorkService unitOfWorkService;
    private final AggregateIdGeneratorService aggregateIdGeneratorService;

    public UserService(UserCustomRepository userCustomRepository,
                       UserFactory userFactory,
                       UnitOfWorkService unitOfWorkService,
                       AggregateIdGeneratorService aggregateIdGeneratorService) {
        this.userCustomRepository = userCustomRepository;
        this.userFactory = userFactory;
        this.unitOfWorkService = unitOfWorkService;
        this.aggregateIdGeneratorService = aggregateIdGeneratorService;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public UserDto getUserById(GetUserByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return userFactory.createUserDto(
                (User) unitOfWorkService.aggregateLoadAndRegisterRead(command.getUserAggregateId(), unitOfWork));
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<UserDto> getStudents(GetStudentsCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return getUsersByRole(Role.STUDENT, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<UserDto> getTeachers(GetTeachersCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return getUsersByRole(Role.TEACHER, unitOfWork);
    }

    private List<UserDto> getUsersByRole(Role role, UnitOfWork unitOfWork) {
        return userCustomRepository.findUserIdsByRole(role).stream()
                .map(userAggregateId -> userFactory.createUserDto(
                        (User) unitOfWorkService.aggregateLoadAndRegisterRead(userAggregateId, unitOfWork)))
                .collect(Collectors.toList());
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public UserDto createUser(CreateUserCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        UserDto userDto = command.getUserDto();
        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();
        User user = userFactory.createUser(aggregateId, userDto.getName(), userDto.getUsername(),
                userDto.getRole());

        unitOfWorkService.registerChanged(user, unitOfWork);
        return userFactory.createUserDto(user);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void activateUser(ActivateUserCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        User oldUser = (User) unitOfWorkService.aggregateLoadAndRegisterRead(command.getUserAggregateId(), unitOfWork);
        User newUser = userFactory.createUserCopy(oldUser);

        newUser.setActive(true);

        unitOfWorkService.registerChanged(newUser, unitOfWork);
        unitOfWorkService.registerEvent(
                new ActivateUserEvent(newUser.getAggregateId(), newUser.isActive()), unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateUserName(UpdateUserNameCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        User oldUser = (User) unitOfWorkService.aggregateLoadAndRegisterRead(command.getUserAggregateId(), unitOfWork);
        User newUser = userFactory.createUserCopy(oldUser);

        newUser.setName(command.getName());

        unitOfWorkService.registerChanged(newUser, unitOfWork);
        unitOfWorkService.registerEvent(
                new UpdateStudentNameEvent(newUser.getAggregateId(), newUser.getName()), unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void anonymizeUser(AnonymizeUserCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        User oldUser = (User) unitOfWorkService.aggregateLoadAndRegisterRead(command.getUserAggregateId(), unitOfWork);
        User newUser = userFactory.createUserCopy(oldUser);

        newUser.setName(QuizzesFull2DomainConstants.ANONYMOUS);
        newUser.setUsername(QuizzesFull2DomainConstants.ANONYMOUS);

        unitOfWorkService.registerChanged(newUser, unitOfWork);
        unitOfWorkService.registerEvent(
                new AnonymizeStudentEvent(newUser.getAggregateId(), newUser.getName(), newUser.getUsername()),
                unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void deleteUser(DeleteUserCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        User oldUser = (User) unitOfWorkService.aggregateLoadAndRegisterRead(command.getUserAggregateId(), unitOfWork);
        User newUser = userFactory.createUserCopy(oldUser);

        newUser.setActive(false);
        newUser.remove();

        unitOfWorkService.registerChanged(newUser, unitOfWork);
        unitOfWorkService.registerEvent(new DeleteUserEvent(newUser.getAggregateId()), unitOfWork);
    }
}
