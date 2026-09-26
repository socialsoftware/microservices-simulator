package pt.ulisboa.tecnico.socialsoftware.trainticket.sagas.priceconfig

import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Import
import org.springframework.transaction.annotation.Transactional
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException
import pt.ulisboa.tecnico.socialsoftware.trainticket.BeanConfigurationSagas
import pt.ulisboa.tecnico.socialsoftware.trainticket.ServiceMapping
import pt.ulisboa.tecnico.socialsoftware.trainticket.TrainticketSpockTest
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.priceconfig.CreatePriceConfigCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.priceconfig.DeletePriceConfigCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.priceconfig.GetPriceConfigByIdCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.priceconfig.GetPriceConfigByRouteAndTrainTypeCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.priceconfig.GetPriceConfigsCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.priceconfig.UpdatePriceConfigCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.exception.TrainticketException
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.priceconfig.aggregate.PriceConfigDto

import static pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.exception.TrainticketErrorMessage.DUPLICATE_PRICE_CONFIG
import static pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.exception.TrainticketErrorMessage.PRICE_CONFIG_NOT_FOUND

@DataJpaTest
@Transactional
@Import(LocalBeanConfiguration)
class PriceConfigServiceTest extends TrainticketSpockTest {

    def "getPriceConfigById: reads back the persisted price config through a fresh UnitOfWork"() {
        // Spec: plan.md §7 PriceConfig - GetPriceConfigById
        given:
        def priceConfigAggregateId = createPriceConfig()

        when:
        def result = priceConfigService.getPriceConfigById(new GetPriceConfigByIdCommand(
                unitOfWorkService.createUnitOfWork("getPriceConfigById"), ServiceMapping.PRICE_CONFIG.serviceName,
                priceConfigAggregateId))

        then:
        result.aggregateId == priceConfigAggregateId
        result.routeAggregateId == PRICE_CONFIG_ROUTE_AGGREGATE_ID
        result.trainTypeAggregateId == PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID
        result.basicPriceRate == PRICE_CONFIG_BASIC_RATE
        result.firstClassPriceRate == PRICE_CONFIG_FIRST_CLASS_RATE
        result.isActive()
    }

    def "getPriceConfigById: unknown aggregate id"() {
        // Spec: plan.md §7 PriceConfig - GetPriceConfigById; Path A (aggregateLoadAndRegisterRead)
        when:
        priceConfigService.getPriceConfigById(new GetPriceConfigByIdCommand(
                unitOfWorkService.createUnitOfWork("getPriceConfigById"), ServiceMapping.PRICE_CONFIG.serviceName,
                NONEXISTENT_AGGREGATE_ID))

        then:
        thrown(SimulatorException)
    }

    def "getPriceConfigs: returns every persisted price config"() {
        // Spec: plan.md §7 PriceConfig - GetPriceConfigs
        given:
        def firstAggregateId = createPriceConfig(PRICE_CONFIG_ROUTE_AGGREGATE_ID,
                PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID,
                PRICE_CONFIG_BASIC_RATE, PRICE_CONFIG_FIRST_CLASS_RATE)
        def secondAggregateId = createPriceConfig(PRICE_CONFIG_ROUTE_AGGREGATE_ID_TWO,
                PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID_TWO,
                PRICE_CONFIG_BASIC_RATE_TWO, PRICE_CONFIG_FIRST_CLASS_RATE_TWO)

        when:
        def result = priceConfigService.getPriceConfigs(new GetPriceConfigsCommand(
                unitOfWorkService.createUnitOfWork("getPriceConfigs"), ServiceMapping.PRICE_CONFIG.serviceName))

        then:
        result.size() == 2
        def first = result.find { it.aggregateId == firstAggregateId }
        def second = result.find { it.aggregateId == secondAggregateId }
        first.routeAggregateId == PRICE_CONFIG_ROUTE_AGGREGATE_ID
        first.trainTypeAggregateId == PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID
        first.basicPriceRate == PRICE_CONFIG_BASIC_RATE
        first.firstClassPriceRate == PRICE_CONFIG_FIRST_CLASS_RATE
        second.routeAggregateId == PRICE_CONFIG_ROUTE_AGGREGATE_ID_TWO
        second.trainTypeAggregateId == PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID_TWO
        second.basicPriceRate == PRICE_CONFIG_BASIC_RATE_TWO
        second.firstClassPriceRate == PRICE_CONFIG_FIRST_CLASS_RATE_TWO
    }

    def "getPriceConfigs: no price config exists"() {
        // Spec: plan.md §7 PriceConfig - GetPriceConfigs; an empty result is a valid answer
        when:
        def result = priceConfigService.getPriceConfigs(new GetPriceConfigsCommand(
                unitOfWorkService.createUnitOfWork("getPriceConfigs"), ServiceMapping.PRICE_CONFIG.serviceName))

        then:
        result.isEmpty()
    }

    def "getPriceConfigByRouteAndTrainType: reads back the configuration of the pair"() {
        // Spec: plan.md §7 PriceConfig - GetPriceConfigByRouteAndTrainType
        given: 'two configurations differing in the route and train type they configure'
        def priceConfigAggregateId = createPriceConfig(PRICE_CONFIG_ROUTE_AGGREGATE_ID,
                PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID,
                PRICE_CONFIG_BASIC_RATE, PRICE_CONFIG_FIRST_CLASS_RATE)
        createPriceConfig(PRICE_CONFIG_ROUTE_AGGREGATE_ID_TWO, PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID_TWO,
                PRICE_CONFIG_BASIC_RATE_TWO, PRICE_CONFIG_FIRST_CLASS_RATE_TWO)

        when:
        def result = priceConfigService.getPriceConfigByRouteAndTrainType(new GetPriceConfigByRouteAndTrainTypeCommand(
                unitOfWorkService.createUnitOfWork("getPriceConfigByRouteAndTrainType"), ServiceMapping.PRICE_CONFIG.serviceName,
                PRICE_CONFIG_ROUTE_AGGREGATE_ID, PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID))

        then:
        result.aggregateId == priceConfigAggregateId
        result.routeAggregateId == PRICE_CONFIG_ROUTE_AGGREGATE_ID
        result.trainTypeAggregateId == PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID
        result.basicPriceRate == PRICE_CONFIG_BASIC_RATE
        result.firstClassPriceRate == PRICE_CONFIG_FIRST_CLASS_RATE
    }

    def "getPriceConfigByRouteAndTrainType: no configuration exists for the pair"() {
        // Spec: plan.md §7 PriceConfig - GetPriceConfigByRouteAndTrainType; Path B (custom repository)
        given: 'a configuration exists for a different train type on the same route'
        createPriceConfig(PRICE_CONFIG_ROUTE_AGGREGATE_ID, PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID_TWO,
                PRICE_CONFIG_BASIC_RATE, PRICE_CONFIG_FIRST_CLASS_RATE)

        when:
        priceConfigService.getPriceConfigByRouteAndTrainType(new GetPriceConfigByRouteAndTrainTypeCommand(
                unitOfWorkService.createUnitOfWork("getPriceConfigByRouteAndTrainType"), ServiceMapping.PRICE_CONFIG.serviceName,
                PRICE_CONFIG_ROUTE_AGGREGATE_ID, PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID))

        then:
        def ex = thrown(TrainticketException)
        ex.message == PRICE_CONFIG_NOT_FOUND
    }

    def "createPriceConfig: persisted and readable through a fresh UnitOfWork"() {
        // Spec: plan.md §7 PriceConfig - CreatePriceConfig postconditions
        when:
        def result = priceConfigService.createPriceConfig(new CreatePriceConfigCommand(
                unitOfWorkService.createUnitOfWork("createPriceConfig"), ServiceMapping.PRICE_CONFIG.serviceName,
                new PriceConfigDto(PRICE_CONFIG_ROUTE_AGGREGATE_ID, PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID,
                        PRICE_CONFIG_BASIC_RATE, PRICE_CONFIG_FIRST_CLASS_RATE)))

        then: 'read back through a second, fresh UnitOfWork'
        def readBack = priceConfigService.getPriceConfigById(new GetPriceConfigByIdCommand(
                unitOfWorkService.createUnitOfWork("check"), ServiceMapping.PRICE_CONFIG.serviceName,
                result.aggregateId))
        readBack.routeAggregateId == PRICE_CONFIG_ROUTE_AGGREGATE_ID
        readBack.trainTypeAggregateId == PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID
        readBack.basicPriceRate == PRICE_CONFIG_BASIC_RATE
        readBack.firstClassPriceRate == PRICE_CONFIG_FIRST_CLASS_RATE
        readBack.isActive()
    }

    def "createPriceConfig: DUPLICATE_PRICE_CONFIG violation"() {
        // Spec: plan.md §7 PriceConfig - rule UNIQUE_PRICE_CONFIG_PER_ROUTE_AND_TRAIN_TYPE (P3, own table, create only)
        given: 'a configuration already covers the route and train type'
        createPriceConfig(PRICE_CONFIG_ROUTE_AGGREGATE_ID, PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID)

        when:
        priceConfigService.createPriceConfig(new CreatePriceConfigCommand(
                unitOfWorkService.createUnitOfWork("createPriceConfig"), ServiceMapping.PRICE_CONFIG.serviceName,
                new PriceConfigDto(PRICE_CONFIG_ROUTE_AGGREGATE_ID, PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID,
                        PRICE_CONFIG_BASIC_RATE_TWO, PRICE_CONFIG_FIRST_CLASS_RATE_TWO)))

        then:
        def ex = thrown(TrainticketException)
        ex.message == DUPLICATE_PRICE_CONFIG
    }

    def "createPriceConfig: the pair is free again once the holding configuration is deleted"() {
        // Spec: plan.md §7 PriceConfig - rule UNIQUE_PRICE_CONFIG_PER_ROUTE_AND_TRAIN_TYPE (P3, own table, create only)
        given: 'the configuration covering the pair has been deleted'
        def deletedAggregateId = createPriceConfig(PRICE_CONFIG_ROUTE_AGGREGATE_ID,
                PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID)
        priceConfigService.deletePriceConfig(new DeletePriceConfigCommand(
                unitOfWorkService.createUnitOfWork("deletePriceConfig"), ServiceMapping.PRICE_CONFIG.serviceName,
                deletedAggregateId))

        when:
        def result = priceConfigService.createPriceConfig(new CreatePriceConfigCommand(
                unitOfWorkService.createUnitOfWork("createPriceConfig"), ServiceMapping.PRICE_CONFIG.serviceName,
                new PriceConfigDto(PRICE_CONFIG_ROUTE_AGGREGATE_ID, PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID,
                        PRICE_CONFIG_BASIC_RATE_TWO, PRICE_CONFIG_FIRST_CLASS_RATE_TWO)))

        then: 'the freed pair is accepted'
        notThrown(TrainticketException)
        priceConfigService.getPriceConfigById(new GetPriceConfigByIdCommand(
                unitOfWorkService.createUnitOfWork("check"), ServiceMapping.PRICE_CONFIG.serviceName,
                result.aggregateId)).basicPriceRate == PRICE_CONFIG_BASIC_RATE_TWO
    }

    def "createPriceConfig: the same route is configurable for a second train type"() {
        // Spec: plan.md §7 PriceConfig - rule UNIQUE_PRICE_CONFIG_PER_ROUTE_AND_TRAIN_TYPE constrains the pair, not either id
        given:
        createPriceConfig(PRICE_CONFIG_ROUTE_AGGREGATE_ID, PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID)

        when:
        def result = priceConfigService.createPriceConfig(new CreatePriceConfigCommand(
                unitOfWorkService.createUnitOfWork("createPriceConfig"), ServiceMapping.PRICE_CONFIG.serviceName,
                new PriceConfigDto(PRICE_CONFIG_ROUTE_AGGREGATE_ID, PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID_TWO,
                        PRICE_CONFIG_BASIC_RATE_TWO, PRICE_CONFIG_FIRST_CLASS_RATE_TWO)))

        then:
        notThrown(TrainticketException)
        priceConfigService.getPriceConfigById(new GetPriceConfigByIdCommand(
                unitOfWorkService.createUnitOfWork("check"), ServiceMapping.PRICE_CONFIG.serviceName,
                result.aggregateId)).trainTypeAggregateId == PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID_TWO
    }

    def "updatePriceConfig: new rates persisted and readable through a fresh UnitOfWork"() {
        // Spec: plan.md §7 PriceConfig - UpdatePriceConfig postconditions
        given:
        def priceConfigAggregateId = createPriceConfig()

        when:
        priceConfigService.updatePriceConfig(new UpdatePriceConfigCommand(
                unitOfWorkService.createUnitOfWork("updatePriceConfig"), ServiceMapping.PRICE_CONFIG.serviceName,
                priceConfigAggregateId,
                new PriceConfigDto(PRICE_CONFIG_ROUTE_AGGREGATE_ID, PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID,
                        PRICE_CONFIG_BASIC_RATE_TWO, PRICE_CONFIG_FIRST_CLASS_RATE_TWO)))

        then: 'read back through a second, fresh UnitOfWork'
        def readBack = priceConfigService.getPriceConfigById(new GetPriceConfigByIdCommand(
                unitOfWorkService.createUnitOfWork("check"), ServiceMapping.PRICE_CONFIG.serviceName,
                priceConfigAggregateId))
        readBack.basicPriceRate == PRICE_CONFIG_BASIC_RATE_TWO
        readBack.firstClassPriceRate == PRICE_CONFIG_FIRST_CLASS_RATE_TWO
        readBack.routeAggregateId == PRICE_CONFIG_ROUTE_AGGREGATE_ID
        readBack.trainTypeAggregateId == PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID
    }

    def "updatePriceConfig: unknown aggregate id"() {
        // Spec: plan.md §7 PriceConfig - UpdatePriceConfig; Path A (aggregateLoadAndRegisterRead)
        when:
        priceConfigService.updatePriceConfig(new UpdatePriceConfigCommand(
                unitOfWorkService.createUnitOfWork("updatePriceConfig"), ServiceMapping.PRICE_CONFIG.serviceName,
                NONEXISTENT_AGGREGATE_ID,
                new PriceConfigDto(PRICE_CONFIG_ROUTE_AGGREGATE_ID, PRICE_CONFIG_TRAIN_TYPE_AGGREGATE_ID,
                        PRICE_CONFIG_BASIC_RATE_TWO, PRICE_CONFIG_FIRST_CLASS_RATE_TWO)))

        then:
        thrown(SimulatorException)
    }

    def "deletePriceConfig: the deleted price config is no longer loadable"() {
        // Spec: plan.md §7 PriceConfig - DeletePriceConfig (soft delete)
        given:
        def priceConfigAggregateId = createPriceConfig()

        when:
        priceConfigService.deletePriceConfig(new DeletePriceConfigCommand(
                unitOfWorkService.createUnitOfWork("deletePriceConfig"), ServiceMapping.PRICE_CONFIG.serviceName,
                priceConfigAggregateId))

        and: 'read back through a second, fresh UnitOfWork'
        priceConfigService.getPriceConfigById(new GetPriceConfigByIdCommand(
                unitOfWorkService.createUnitOfWork("check"), ServiceMapping.PRICE_CONFIG.serviceName,
                priceConfigAggregateId))

        then:
        thrown(SimulatorException)
    }

    def "deletePriceConfig: unknown aggregate id"() {
        // Spec: plan.md §7 PriceConfig - DeletePriceConfig; Path A (aggregateLoadAndRegisterRead)
        when:
        priceConfigService.deletePriceConfig(new DeletePriceConfigCommand(
                unitOfWorkService.createUnitOfWork("deletePriceConfig"), ServiceMapping.PRICE_CONFIG.serviceName,
                NONEXISTENT_AGGREGATE_ID))

        then:
        thrown(SimulatorException)
    }

    @TestConfiguration
    static class LocalBeanConfiguration extends BeanConfigurationSagas {}
}
