package pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.station.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.station.CreateStationCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.station.DeleteStationCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.station.GetStationByIdCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.station.GetStationsCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.station.UpdateStationCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.station.aggregate.Station;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.station.aggregate.StationCustomRepository;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.station.aggregate.StationDto;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.station.aggregate.StationFactory;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.station.aggregate.StationRepository;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.exception.TrainticketException;

import java.util.ArrayList;
import java.util.List;

import static pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.exception.TrainticketErrorMessage.DUPLICATE_STATION_NAME;

@Service
public class StationService {
    @Autowired
    private AggregateIdGeneratorService aggregateIdGeneratorService;

    @Autowired
    private StationFactory stationFactory;

    private final StationRepository stationRepository;
    private final StationCustomRepository stationCustomRepository;
    private final UnitOfWorkService unitOfWorkService;

    public StationService(UnitOfWorkService unitOfWorkService,
                          StationRepository stationRepository,
                          StationCustomRepository stationCustomRepository) {
        this.unitOfWorkService = unitOfWorkService;
        this.stationRepository = stationRepository;
        this.stationCustomRepository = stationCustomRepository;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public StationDto getStationById(GetStationByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return stationFactory.createStationDto(
                (Station) unitOfWorkService.aggregateLoadAndRegisterRead(command.getStationAggregateId(), unitOfWork));
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<StationDto> getStations(GetStationsCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        List<StationDto> stations = new ArrayList<>();
        for (Station station : stationCustomRepository.findAllLatestActive()) {
            stations.add(stationFactory.createStationDto(
                    (Station) unitOfWorkService.aggregateLoadAndRegisterRead(station.getAggregateId(), unitOfWork)));
        }
        return stations;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public StationDto createStation(CreateStationCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        StationDto stationDto = command.getStationDto();
        checkNameIsUnique(stationDto.getName(), null);

        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();
        Station station = stationFactory.createStation(aggregateId, stationDto);

        unitOfWorkService.registerChanged(station, unitOfWork);
        return stationFactory.createStationDto(station);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateStation(UpdateStationCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer stationAggregateId = command.getStationAggregateId();
        StationDto stationDto = command.getStationDto();
        checkNameIsUnique(stationDto.getName(), stationAggregateId);

        Station oldStation = (Station) unitOfWorkService.aggregateLoadAndRegisterRead(stationAggregateId, unitOfWork);
        Station newStation = stationFactory.createStationCopy(oldStation);
        newStation.setName(stationDto.getName());
        newStation.setStayTime(stationDto.getStayTime());

        unitOfWorkService.registerChanged(newStation, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void deleteStation(DeleteStationCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Station oldStation = (Station) unitOfWorkService.aggregateLoadAndRegisterRead(command.getStationAggregateId(), unitOfWork);
        Station newStation = stationFactory.createStationCopy(oldStation);
        newStation.remove();

        unitOfWorkService.registerChanged(newStation, unitOfWork);
    }

    private void checkNameIsUnique(String name, Integer stationAggregateIdUnderChange) {
        for (Station station : stationCustomRepository.findAllLatestActive()) {
            if (station.getAggregateId().equals(stationAggregateIdUnderChange)) {
                continue;
            }
            if (station.getName().equals(name)) {
                throw new TrainticketException(DUPLICATE_STATION_NAME);
            }
        }
    }
}
