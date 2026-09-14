package pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.user.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.quizzes.commands.user.*;
import pt.ulisboa.tecnico.socialsoftware.quizzes.events.DeleteUserEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.exception.QuizzesException;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.user.aggregate.*;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.exception.QuizzesErrorMessage.USER_ACTIVE;
import static pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.exception.QuizzesErrorMessage.USER_NOT_ACTIVE;

@Service
public class UserService {

    @Autowired
    private AggregateIdGeneratorService aggregateIdGeneratorService;

    private final UserRepository userRepository;

    private final UnitOfWorkService<UnitOfWork> unitOfWorkService;

    @Autowired
    private UserFactory userFactory;

    public UserService(UnitOfWorkService unitOfWorkService, UserRepository userRepository) {
        this.unitOfWorkService = unitOfWorkService;
        this.userRepository = userRepository;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public UserDto getUserById(GetUserByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return userFactory.createUserDto((User) unitOfWorkService.aggregateLoadAndRegisterRead(command.getAggregateId(), unitOfWork));
    }

    /*simple user creation*/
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
    public void activateUser(ActivateUserCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        User oldUser = (User) unitOfWorkService.aggregateLoadAndRegisterRead(command.getUserAggregateId(), unitOfWork);
        if (oldUser.isActive()) {
            throw new QuizzesException(USER_ACTIVE);
        }
        User newUser = userFactory.createUserFromExisting(oldUser);
        newUser.setActive(true);
        unitOfWorkService.registerChanged(newUser, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void deactivateUser(DeactivateUserCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        User oldUser = (User) unitOfWorkService.aggregateLoadAndRegisterRead(command.getUserAggregateId(), unitOfWork);
        if (!oldUser.isActive()) {
            throw new QuizzesException(USER_NOT_ACTIVE);
        }
        User newUser = userFactory.createUserFromExisting(oldUser);
        newUser.setActive(false);
        unitOfWorkService.registerChanged(newUser, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void deleteUser(DeleteUserCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        User oldUser = (User) unitOfWorkService.aggregateLoadAndRegisterRead(command.getUserAggregateId(), unitOfWork);
        User newUser = userFactory.createUserFromExisting(oldUser);
        newUser.remove();
        unitOfWorkService.registerChanged(newUser, unitOfWork);
        unitOfWorkService.registerEvent(new DeleteUserEvent(newUser.getAggregateId()), unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<UserDto> getStudents(GetStudentsCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Set<Integer> studentsIds = userRepository.findAll().stream()
                .filter(u -> u.getRole().equals(Role.STUDENT))
                .map(User::getAggregateId)
                .collect(Collectors.toSet());
        return studentsIds.stream()
                .map(id -> (User) unitOfWorkService.aggregateLoadAndRegisterRead(id, unitOfWork))
                .map(UserDto::new)
                .collect(Collectors.toList());
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<UserDto> getTeachers(GetTeachersCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Set<Integer> teacherIds = userRepository.findAll().stream()
                .filter(u -> u.getRole().equals(Role.TEACHER))
                .map(User::getAggregateId)
                .collect(Collectors.toSet());
        return teacherIds.stream()
                .map(id -> (User) unitOfWorkService.aggregateLoadAndRegisterRead(id, unitOfWork))
                .map(UserDto::new)
                .collect(Collectors.toList());
    }
}

