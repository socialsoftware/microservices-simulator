package pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.traintype.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.traintype.CreateTrainTypeCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.traintype.DeleteTrainTypeCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.traintype.GetTrainTypeByIdCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.traintype.GetTrainTypesCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.traintype.UpdateTrainTypeCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.traintype.aggregate.TrainType;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.traintype.aggregate.TrainTypeCustomRepository;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.traintype.aggregate.TrainTypeDto;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.traintype.aggregate.TrainTypeFactory;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.traintype.aggregate.TrainTypeRepository;

import java.util.ArrayList;
import java.util.List;

@Service
public class TrainTypeService {
    @Autowired
    private AggregateIdGeneratorService aggregateIdGeneratorService;

    @Autowired
    private TrainTypeFactory trainTypeFactory;

    private final TrainTypeRepository trainTypeRepository;
    private final TrainTypeCustomRepository trainTypeCustomRepository;
    private final UnitOfWorkService unitOfWorkService;

    public TrainTypeService(UnitOfWorkService unitOfWorkService,
                            TrainTypeRepository trainTypeRepository,
                            TrainTypeCustomRepository trainTypeCustomRepository) {
        this.unitOfWorkService = unitOfWorkService;
        this.trainTypeRepository = trainTypeRepository;
        this.trainTypeCustomRepository = trainTypeCustomRepository;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TrainTypeDto getTrainTypeById(GetTrainTypeByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return trainTypeFactory.createTrainTypeDto(
                (TrainType) unitOfWorkService.aggregateLoadAndRegisterRead(command.getTrainTypeAggregateId(), unitOfWork));
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<TrainTypeDto> getTrainTypes(GetTrainTypesCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        List<TrainTypeDto> trainTypes = new ArrayList<>();
        for (TrainType trainType : trainTypeCustomRepository.findAllLatestActive()) {
            trainTypes.add(trainTypeFactory.createTrainTypeDto(
                    (TrainType) unitOfWorkService.aggregateLoadAndRegisterRead(trainType.getAggregateId(), unitOfWork)));
        }
        return trainTypes;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TrainTypeDto createTrainType(CreateTrainTypeCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();
        TrainType trainType = trainTypeFactory.createTrainType(aggregateId, command.getTrainTypeDto());

        unitOfWorkService.registerChanged(trainType, unitOfWork);
        return trainTypeFactory.createTrainTypeDto(trainType);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateTrainType(UpdateTrainTypeCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        TrainTypeDto trainTypeDto = command.getTrainTypeDto();
        TrainType oldTrainType = (TrainType) unitOfWorkService.aggregateLoadAndRegisterRead(command.getTrainTypeAggregateId(), unitOfWork);
        TrainType newTrainType = trainTypeFactory.createTrainTypeCopy(oldTrainType);
        newTrainType.setEconomyClassSeats(trainTypeDto.getEconomyClassSeats());
        newTrainType.setFirstClassSeats(trainTypeDto.getFirstClassSeats());
        newTrainType.setAverageSpeed(trainTypeDto.getAverageSpeed());

        unitOfWorkService.registerChanged(newTrainType, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void deleteTrainType(DeleteTrainTypeCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        TrainType oldTrainType = (TrainType) unitOfWorkService.aggregateLoadAndRegisterRead(command.getTrainTypeAggregateId(), unitOfWork);
        TrainType newTrainType = trainTypeFactory.createTrainTypeCopy(oldTrainType);
        newTrainType.remove();

        unitOfWorkService.registerChanged(newTrainType, unitOfWork);
    }
}
