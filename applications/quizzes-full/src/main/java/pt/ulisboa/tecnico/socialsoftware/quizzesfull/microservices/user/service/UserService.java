package pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.user.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.user.AnonymizeUserCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.user.CreateUserCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.user.DeleteUserCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.user.GetUserByIdCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.user.UpdateUserNameCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.AnonymizeStudentEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DeleteUserEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.UpdateStudentNameEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.user.aggregate.User;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.user.aggregate.UserDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.user.aggregate.UserFactory;

@Service
public class UserService {

    @Autowired
    private AggregateIdGeneratorService aggregateIdGeneratorService;

    @Autowired
    private UserFactory userFactory;

    private final UnitOfWorkService<UnitOfWork> unitOfWorkService;

    public UserService(UnitOfWorkService unitOfWorkService) {
        this.unitOfWorkService = unitOfWorkService;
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
    public UserDto createUser(CreateUserCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();
        User user = userFactory.createUser(aggregateId, command.getUserDto());
        unitOfWorkService.registerChanged(user, unitOfWork);
        return userFactory.createUserDto(user);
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

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateUserName(UpdateUserNameCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        String newName = command.getNewName();
        User oldUser = (User) unitOfWorkService.aggregateLoadAndRegisterRead(command.getUserAggregateId(), unitOfWork);
        User newUser = userFactory.createUserCopy(oldUser);
        newUser.setName(newName);
        unitOfWorkService.registerChanged(newUser, unitOfWork);
        unitOfWorkService.registerEvent(new UpdateStudentNameEvent(newUser.getAggregateId(), newName), unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void anonymizeUser(AnonymizeUserCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        User oldUser = (User) unitOfWorkService.aggregateLoadAndRegisterRead(command.getUserAggregateId(), unitOfWork);
        User newUser = userFactory.createUserCopy(oldUser);
        newUser.setName("ANONYMOUS");
        newUser.setUsername("ANONYMOUS");
        unitOfWorkService.registerChanged(newUser, unitOfWork);
        unitOfWorkService.registerEvent(
                new AnonymizeStudentEvent(newUser.getAggregateId(), "ANONYMOUS", "ANONYMOUS"), unitOfWork);
    }
}
