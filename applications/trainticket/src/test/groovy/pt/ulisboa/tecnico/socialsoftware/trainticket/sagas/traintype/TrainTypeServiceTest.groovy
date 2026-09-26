package pt.ulisboa.tecnico.socialsoftware.trainticket.sagas.traintype

import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Import
import org.springframework.transaction.annotation.Transactional
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException
import pt.ulisboa.tecnico.socialsoftware.trainticket.BeanConfigurationSagas
import pt.ulisboa.tecnico.socialsoftware.trainticket.ServiceMapping
import pt.ulisboa.tecnico.socialsoftware.trainticket.TrainticketSpockTest
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.traintype.CreateTrainTypeCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.traintype.DeleteTrainTypeCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.traintype.GetTrainTypeByIdCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.traintype.GetTrainTypesCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.traintype.UpdateTrainTypeCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.traintype.aggregate.TrainTypeDto

@DataJpaTest
@Transactional
@Import(LocalBeanConfiguration)
class TrainTypeServiceTest extends TrainticketSpockTest {

    def "getTrainTypeById: reads back the persisted train type through a fresh UnitOfWork"() {
        // Spec: plan.md §2 TrainType - GetTrainTypeById
        given:
        def trainTypeAggregateId = createTrainType(TRAIN_TYPE_NAME, TRAIN_TYPE_ECONOMY_CLASS_SEATS,
                TRAIN_TYPE_FIRST_CLASS_SEATS, TRAIN_TYPE_AVERAGE_SPEED)

        when:
        def result = trainTypeService.getTrainTypeById(new GetTrainTypeByIdCommand(
                unitOfWorkService.createUnitOfWork("getTrainTypeById"), ServiceMapping.TRAIN_TYPE.serviceName,
                trainTypeAggregateId))

        then:
        result.aggregateId == trainTypeAggregateId
        result.name == TRAIN_TYPE_NAME
        result.economyClassSeats == TRAIN_TYPE_ECONOMY_CLASS_SEATS
        result.firstClassSeats == TRAIN_TYPE_FIRST_CLASS_SEATS
        result.averageSpeed == TRAIN_TYPE_AVERAGE_SPEED
        result.isActive()
    }

    def "getTrainTypeById: unknown aggregate id"() {
        // Spec: plan.md §2 TrainType - GetTrainTypeById; Path A (aggregateLoadAndRegisterRead)
        when:
        trainTypeService.getTrainTypeById(new GetTrainTypeByIdCommand(
                unitOfWorkService.createUnitOfWork("getTrainTypeById"), ServiceMapping.TRAIN_TYPE.serviceName,
                NONEXISTENT_AGGREGATE_ID))

        then:
        thrown(SimulatorException)
    }

    def "getTrainTypes: returns every persisted train type"() {
        // Spec: plan.md §2 TrainType - GetTrainTypes
        given:
        def firstAggregateId = createTrainType(TRAIN_TYPE_NAME, TRAIN_TYPE_ECONOMY_CLASS_SEATS,
                TRAIN_TYPE_FIRST_CLASS_SEATS, TRAIN_TYPE_AVERAGE_SPEED)
        def secondAggregateId = createTrainType(TRAIN_TYPE_NAME_TWO, TRAIN_TYPE_SEATS_ONE,
                TRAIN_TYPE_SEATS_ZERO, TRAIN_TYPE_AVERAGE_SPEED_ONE)

        when:
        def result = trainTypeService.getTrainTypes(new GetTrainTypesCommand(
                unitOfWorkService.createUnitOfWork("getTrainTypes"), ServiceMapping.TRAIN_TYPE.serviceName))

        then:
        result.size() == 2
        def first = result.find { it.aggregateId == firstAggregateId }
        def second = result.find { it.aggregateId == secondAggregateId }
        first.name == TRAIN_TYPE_NAME
        first.economyClassSeats == TRAIN_TYPE_ECONOMY_CLASS_SEATS
        first.firstClassSeats == TRAIN_TYPE_FIRST_CLASS_SEATS
        first.averageSpeed == TRAIN_TYPE_AVERAGE_SPEED
        second.name == TRAIN_TYPE_NAME_TWO
        second.economyClassSeats == TRAIN_TYPE_SEATS_ONE
        second.firstClassSeats == TRAIN_TYPE_SEATS_ZERO
        second.averageSpeed == TRAIN_TYPE_AVERAGE_SPEED_ONE
    }

    def "getTrainTypes: returns an empty list when no train type exists"() {
        // Spec: plan.md §2 TrainType - GetTrainTypes
        when:
        def result = trainTypeService.getTrainTypes(new GetTrainTypesCommand(
                unitOfWorkService.createUnitOfWork("getTrainTypes"), ServiceMapping.TRAIN_TYPE.serviceName))

        then:
        result.isEmpty()
    }

    def "createTrainType: persisted and readable through a fresh UnitOfWork"() {
        // Spec: plan.md §2 TrainType - CreateTrainType
        when:
        def created = trainTypeService.createTrainType(new CreateTrainTypeCommand(
                unitOfWorkService.createUnitOfWork("createTrainType"), ServiceMapping.TRAIN_TYPE.serviceName,
                new TrainTypeDto(TRAIN_TYPE_NAME, TRAIN_TYPE_ECONOMY_CLASS_SEATS,
                        TRAIN_TYPE_FIRST_CLASS_SEATS, TRAIN_TYPE_AVERAGE_SPEED)))

        then: 'read back through a second, fresh UnitOfWork'
        def readBack = trainTypeService.getTrainTypeById(new GetTrainTypeByIdCommand(
                unitOfWorkService.createUnitOfWork("check"), ServiceMapping.TRAIN_TYPE.serviceName,
                created.aggregateId))
        readBack.aggregateId == created.aggregateId
        readBack.name == TRAIN_TYPE_NAME
        readBack.economyClassSeats == TRAIN_TYPE_ECONOMY_CLASS_SEATS
        readBack.firstClassSeats == TRAIN_TYPE_FIRST_CLASS_SEATS
        readBack.averageSpeed == TRAIN_TYPE_AVERAGE_SPEED
        readBack.isActive()
    }

    def "updateTrainType: new seat counts and speed persisted, name untouched"() {
        // Spec: plan.md §2 TrainType - UpdateTrainType; rule TRAIN_TYPE_NAME_FINAL (name is not updatable)
        given:
        def trainTypeAggregateId = createTrainType(TRAIN_TYPE_NAME, TRAIN_TYPE_ECONOMY_CLASS_SEATS,
                TRAIN_TYPE_FIRST_CLASS_SEATS, TRAIN_TYPE_AVERAGE_SPEED)

        when:
        trainTypeService.updateTrainType(new UpdateTrainTypeCommand(
                unitOfWorkService.createUnitOfWork("updateTrainType"), ServiceMapping.TRAIN_TYPE.serviceName,
                trainTypeAggregateId,
                new TrainTypeDto(TRAIN_TYPE_NAME_TWO, TRAIN_TYPE_SEATS_ONE,
                        TRAIN_TYPE_SEATS_ZERO, TRAIN_TYPE_AVERAGE_SPEED_ONE)))

        then: 'read back through a second, fresh UnitOfWork'
        def readBack = trainTypeService.getTrainTypeById(new GetTrainTypeByIdCommand(
                unitOfWorkService.createUnitOfWork("check"), ServiceMapping.TRAIN_TYPE.serviceName,
                trainTypeAggregateId))
        readBack.economyClassSeats == TRAIN_TYPE_SEATS_ONE
        readBack.firstClassSeats == TRAIN_TYPE_SEATS_ZERO
        readBack.averageSpeed == TRAIN_TYPE_AVERAGE_SPEED_ONE
        readBack.name == TRAIN_TYPE_NAME
    }

    def "updateTrainType: unknown aggregate id"() {
        // Spec: plan.md §2 TrainType - UpdateTrainType; Path A (aggregateLoadAndRegisterRead)
        when:
        trainTypeService.updateTrainType(new UpdateTrainTypeCommand(
                unitOfWorkService.createUnitOfWork("updateTrainType"), ServiceMapping.TRAIN_TYPE.serviceName,
                NONEXISTENT_AGGREGATE_ID,
                new TrainTypeDto(TRAIN_TYPE_NAME, TRAIN_TYPE_SEATS_ONE,
                        TRAIN_TYPE_SEATS_ZERO, TRAIN_TYPE_AVERAGE_SPEED_ONE)))

        then:
        thrown(SimulatorException)
    }

    def "deleteTrainType: soft-deleted train type is no longer loadable"() {
        // Spec: plan.md §2 TrainType - DeleteTrainType (soft delete)
        given:
        def trainTypeAggregateId = createTrainType(TRAIN_TYPE_NAME, TRAIN_TYPE_ECONOMY_CLASS_SEATS,
                TRAIN_TYPE_FIRST_CLASS_SEATS, TRAIN_TYPE_AVERAGE_SPEED)

        when:
        trainTypeService.deleteTrainType(new DeleteTrainTypeCommand(
                unitOfWorkService.createUnitOfWork("deleteTrainType"), ServiceMapping.TRAIN_TYPE.serviceName,
                trainTypeAggregateId))

        and: 'read back through a second, fresh UnitOfWork'
        trainTypeService.getTrainTypeById(new GetTrainTypeByIdCommand(
                unitOfWorkService.createUnitOfWork("check"), ServiceMapping.TRAIN_TYPE.serviceName,
                trainTypeAggregateId))

        then: 'DELETED aggregate is not loadable'
        thrown(SimulatorException)
    }

    def "deleteTrainType: unknown aggregate id"() {
        // Spec: plan.md §2 TrainType - DeleteTrainType; Path A (aggregateLoadAndRegisterRead)
        when:
        trainTypeService.deleteTrainType(new DeleteTrainTypeCommand(
                unitOfWorkService.createUnitOfWork("deleteTrainType"), ServiceMapping.TRAIN_TYPE.serviceName,
                NONEXISTENT_AGGREGATE_ID))

        then:
        thrown(SimulatorException)
    }

    @TestConfiguration
    static class LocalBeanConfiguration extends BeanConfigurationSagas {}
}
