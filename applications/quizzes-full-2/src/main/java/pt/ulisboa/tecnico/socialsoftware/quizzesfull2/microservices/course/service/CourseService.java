package pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.course.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.course.CreateCourseCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.course.GetCourseByIdCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.course.GetCoursesCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.course.aggregate.Course;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.course.aggregate.CourseCustomRepository;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.course.aggregate.CourseDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.course.aggregate.CourseFactory;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class CourseService {
    private final CourseCustomRepository courseCustomRepository;
    private final CourseFactory courseFactory;
    private final UnitOfWorkService unitOfWorkService;
    private final AggregateIdGeneratorService aggregateIdGeneratorService;

    public CourseService(CourseCustomRepository courseCustomRepository,
                         CourseFactory courseFactory,
                         UnitOfWorkService unitOfWorkService,
                         AggregateIdGeneratorService aggregateIdGeneratorService) {
        this.courseCustomRepository = courseCustomRepository;
        this.courseFactory = courseFactory;
        this.unitOfWorkService = unitOfWorkService;
        this.aggregateIdGeneratorService = aggregateIdGeneratorService;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public CourseDto getCourseById(GetCourseByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return courseFactory.createCourseDto(
                (Course) unitOfWorkService.aggregateLoadAndRegisterRead(command.getCourseAggregateId(), unitOfWork));
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<CourseDto> getCourses(GetCoursesCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return courseCustomRepository.findAllCourseIds().stream()
                .map(courseAggregateId -> courseFactory.createCourseDto(
                        (Course) unitOfWorkService.aggregateLoadAndRegisterRead(courseAggregateId, unitOfWork)))
                .collect(Collectors.toList());
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public CourseDto createCourse(CreateCourseCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        CourseDto courseDto = command.getCourseDto();
        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();
        Course course = courseFactory.createCourse(aggregateId, courseDto.getName(), courseDto.getType());

        unitOfWorkService.registerChanged(course, unitOfWork);
        return courseFactory.createCourseDto(course);
    }
}
