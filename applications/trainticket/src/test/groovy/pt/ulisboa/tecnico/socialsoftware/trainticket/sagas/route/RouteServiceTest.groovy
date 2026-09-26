package pt.ulisboa.tecnico.socialsoftware.trainticket.sagas.route

import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Import
import org.springframework.transaction.annotation.Transactional
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException
import pt.ulisboa.tecnico.socialsoftware.trainticket.BeanConfigurationSagas
import pt.ulisboa.tecnico.socialsoftware.trainticket.ServiceMapping
import pt.ulisboa.tecnico.socialsoftware.trainticket.TrainticketSpockTest
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.route.CreateRouteCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.route.DeleteRouteCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.route.GetRouteByIdCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.route.GetRoutesByStationCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.route.GetRoutesCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.route.UpdateRouteCommand
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.route.aggregate.RouteDto

@DataJpaTest
@Transactional
@Import(LocalBeanConfiguration)
class RouteServiceTest extends TrainticketSpockTest {

    def "getRouteById: reads back the persisted route through a fresh UnitOfWork"() {
        // Spec: plan.md §4 Route - GetRouteById
        given:
        def startStationAggregateId = createStation(ROUTE_START_STATION_NAME, STATION_STAY_TIME)
        def middleStationAggregateId = createStation(ROUTE_MIDDLE_STATION_NAME, STATION_STAY_TIME)
        def endStationAggregateId = createStation(ROUTE_END_STATION_NAME, STATION_STAY_TIME)
        def routeAggregateId = createRoute(ROUTE_START_STATION_NAME, ROUTE_END_STATION_NAME,
                routeStationsOf([
                        [startStationAggregateId, ROUTE_START_STATION_NAME, ROUTE_DISTANCE_ZERO],
                        [middleStationAggregateId, ROUTE_MIDDLE_STATION_NAME, ROUTE_DISTANCE_MIDDLE],
                        [endStationAggregateId, ROUTE_END_STATION_NAME, ROUTE_DISTANCE_END]
                ]))

        when:
        def result = routeService.getRouteById(new GetRouteByIdCommand(
                unitOfWorkService.createUnitOfWork("getRouteById"), ServiceMapping.ROUTE.serviceName, routeAggregateId))

        then:
        result.aggregateId == routeAggregateId
        result.startStationName == ROUTE_START_STATION_NAME
        result.endStationName == ROUTE_END_STATION_NAME
        result.isActive()

        and: 'the ordered station list is carried by the DTO'
        def ordered = result.routeStations.sort { it.sequence }
        ordered.collect { it.sequence } == [ROUTE_SEQUENCE_ZERO, ROUTE_SEQUENCE_ONE, ROUTE_SEQUENCE_TWO]
        ordered.collect { it.stationAggregateId } ==
                [startStationAggregateId, middleStationAggregateId, endStationAggregateId]
        ordered.collect { it.stationName } ==
                [ROUTE_START_STATION_NAME, ROUTE_MIDDLE_STATION_NAME, ROUTE_END_STATION_NAME]
        ordered.collect { it.distanceFromStart } ==
                [ROUTE_DISTANCE_ZERO, ROUTE_DISTANCE_MIDDLE, ROUTE_DISTANCE_END]
    }

    def "getRouteById: unknown aggregate id"() {
        // Spec: plan.md §4 Route - GetRouteById; Path A (aggregateLoadAndRegisterRead)
        when:
        routeService.getRouteById(new GetRouteByIdCommand(
                unitOfWorkService.createUnitOfWork("getRouteById"), ServiceMapping.ROUTE.serviceName, NONEXISTENT_AGGREGATE_ID))

        then:
        thrown(SimulatorException)
    }

    def "getRoutes: returns every persisted route"() {
        // Spec: plan.md §4 Route - GetRoutes
        given:
        def firstAggregateId = createRoute(ROUTE_START_STATION_NAME, ROUTE_END_STATION_NAME)
        def secondAggregateId = createRoute(ROUTE_MIDDLE_STATION_NAME, ROUTE_OTHER_STATION_NAME)

        when:
        def result = routeService.getRoutes(new GetRoutesCommand(
                unitOfWorkService.createUnitOfWork("getRoutes"), ServiceMapping.ROUTE.serviceName))

        then:
        result.size() == 2
        def first = result.find { it.aggregateId == firstAggregateId }
        def second = result.find { it.aggregateId == secondAggregateId }
        first.startStationName == ROUTE_START_STATION_NAME
        first.endStationName == ROUTE_END_STATION_NAME
        first.routeStations.size() == 2
        second.startStationName == ROUTE_MIDDLE_STATION_NAME
        second.endStationName == ROUTE_OTHER_STATION_NAME
        second.routeStations.size() == 2
    }

    def "getRoutes: returns an empty list when no route exists"() {
        // Spec: plan.md §4 Route - GetRoutes
        when:
        def result = routeService.getRoutes(new GetRoutesCommand(
                unitOfWorkService.createUnitOfWork("getRoutes"), ServiceMapping.ROUTE.serviceName))

        then:
        result.isEmpty()
    }

    def "getRoutesByStation: returns only the routes stopping at the station"() {
        // Spec: plan.md §4 Route - GetRoutesByStation
        given:
        def sharedStationAggregateId = createStation(ROUTE_START_STATION_NAME, STATION_STAY_TIME)
        def middleStationAggregateId = createStation(ROUTE_MIDDLE_STATION_NAME, STATION_STAY_TIME)
        def endStationAggregateId = createStation(ROUTE_END_STATION_NAME, STATION_STAY_TIME)
        def otherStationAggregateId = createStation(ROUTE_OTHER_STATION_NAME, STATION_STAY_TIME)
        def routeThroughMiddle = createRoute(ROUTE_START_STATION_NAME, ROUTE_END_STATION_NAME,
                routeStationsOf([
                        [sharedStationAggregateId, ROUTE_START_STATION_NAME, ROUTE_DISTANCE_ZERO],
                        [middleStationAggregateId, ROUTE_MIDDLE_STATION_NAME, ROUTE_DISTANCE_MIDDLE],
                        [endStationAggregateId, ROUTE_END_STATION_NAME, ROUTE_DISTANCE_END]
                ]))
        def routeAvoidingMiddle = createRoute(ROUTE_START_STATION_NAME, ROUTE_OTHER_STATION_NAME,
                routeStationsOf([
                        [sharedStationAggregateId, ROUTE_START_STATION_NAME, ROUTE_DISTANCE_ZERO],
                        [otherStationAggregateId, ROUTE_OTHER_STATION_NAME, ROUTE_DISTANCE_END]
                ]))

        when:
        def viaMiddle = routeService.getRoutesByStation(new GetRoutesByStationCommand(
                unitOfWorkService.createUnitOfWork("getRoutesByStation"), ServiceMapping.ROUTE.serviceName, middleStationAggregateId))
        def viaShared = routeService.getRoutesByStation(new GetRoutesByStationCommand(
                unitOfWorkService.createUnitOfWork("getRoutesByStation"), ServiceMapping.ROUTE.serviceName, sharedStationAggregateId))

        then:
        viaMiddle.collect { it.aggregateId } == [routeThroughMiddle]
        viaShared.collect { it.aggregateId }.toSet() == [routeThroughMiddle, routeAvoidingMiddle].toSet()
    }

    def "getRoutesByStation: returns an empty list when no route stops at the station"() {
        // Spec: plan.md §4 Route - GetRoutesByStation
        given:
        createRoute(ROUTE_START_STATION_NAME, ROUTE_END_STATION_NAME)
        def unusedStationAggregateId = createStation(ROUTE_OTHER_STATION_NAME, STATION_STAY_TIME)

        when:
        def result = routeService.getRoutesByStation(new GetRoutesByStationCommand(
                unitOfWorkService.createUnitOfWork("getRoutesByStation"), ServiceMapping.ROUTE.serviceName, unusedStationAggregateId))

        then:
        result.isEmpty()
    }

    def "createRoute: persisted and readable through a fresh UnitOfWork"() {
        // Spec: plan.md §4 Route - CreateRoute postconditions
        given:
        def startStationAggregateId = createStation(ROUTE_START_STATION_NAME, STATION_STAY_TIME)
        def middleStationAggregateId = createStation(ROUTE_MIDDLE_STATION_NAME, STATION_STAY_TIME)
        def endStationAggregateId = createStation(ROUTE_END_STATION_NAME, STATION_STAY_TIME)
        def routeStations = routeStationsOf([
                [startStationAggregateId, ROUTE_START_STATION_NAME, ROUTE_DISTANCE_ZERO],
                [middleStationAggregateId, ROUTE_MIDDLE_STATION_NAME, ROUTE_DISTANCE_MIDDLE],
                [endStationAggregateId, ROUTE_END_STATION_NAME, ROUTE_DISTANCE_END]
        ])

        when:
        def created = routeService.createRoute(new CreateRouteCommand(
                unitOfWorkService.createUnitOfWork("createRoute"), ServiceMapping.ROUTE.serviceName,
                new RouteDto(ROUTE_START_STATION_NAME, ROUTE_END_STATION_NAME, routeStations)))

        then: 'read back through a second, fresh UnitOfWork'
        def readBack = routeService.getRouteById(new GetRouteByIdCommand(
                unitOfWorkService.createUnitOfWork("check"), ServiceMapping.ROUTE.serviceName, created.aggregateId))
        readBack.startStationName == ROUTE_START_STATION_NAME
        readBack.endStationName == ROUTE_END_STATION_NAME
        readBack.isActive()

        and: 'the whole station list is persisted'
        def ordered = readBack.routeStations.sort { it.sequence }
        ordered.collect { it.stationAggregateId } ==
                [startStationAggregateId, middleStationAggregateId, endStationAggregateId]
        ordered.collect { it.stationName } ==
                [ROUTE_START_STATION_NAME, ROUTE_MIDDLE_STATION_NAME, ROUTE_END_STATION_NAME]
        ordered.collect { it.distanceFromStart } ==
                [ROUTE_DISTANCE_ZERO, ROUTE_DISTANCE_MIDDLE, ROUTE_DISTANCE_END]
    }

    def "updateRoute: replaces the station list and the endpoint names"() {
        // Spec: plan.md §4 Route - UpdateRoute postconditions
        given: 'a two-station route'
        def startStationAggregateId = createStation(ROUTE_START_STATION_NAME, STATION_STAY_TIME)
        def endStationAggregateId = createStation(ROUTE_END_STATION_NAME, STATION_STAY_TIME)
        def routeAggregateId = createRoute(ROUTE_START_STATION_NAME, ROUTE_END_STATION_NAME,
                routeStationsOf([
                        [startStationAggregateId, ROUTE_START_STATION_NAME, ROUTE_DISTANCE_ZERO],
                        [endStationAggregateId, ROUTE_END_STATION_NAME, ROUTE_DISTANCE_END]
                ]))

        and: 'a replacement list with an inserted stop and a different terminus'
        def middleStationAggregateId = createStation(ROUTE_MIDDLE_STATION_NAME, STATION_STAY_TIME)
        def otherStationAggregateId = createStation(ROUTE_OTHER_STATION_NAME, STATION_STAY_TIME)
        def replacement = routeStationsOf([
                [startStationAggregateId, ROUTE_START_STATION_NAME, ROUTE_DISTANCE_ZERO],
                [middleStationAggregateId, ROUTE_MIDDLE_STATION_NAME, ROUTE_DISTANCE_MIDDLE],
                [otherStationAggregateId, ROUTE_OTHER_STATION_NAME, ROUTE_DISTANCE_END]
        ])

        when:
        routeService.updateRoute(new UpdateRouteCommand(
                unitOfWorkService.createUnitOfWork("updateRoute"), ServiceMapping.ROUTE.serviceName, routeAggregateId,
                new RouteDto(ROUTE_START_STATION_NAME, ROUTE_OTHER_STATION_NAME, replacement)))

        then: 'read back through a second, fresh UnitOfWork'
        def readBack = routeService.getRouteById(new GetRouteByIdCommand(
                unitOfWorkService.createUnitOfWork("check"), ServiceMapping.ROUTE.serviceName, routeAggregateId))
        readBack.startStationName == ROUTE_START_STATION_NAME
        readBack.endStationName == ROUTE_OTHER_STATION_NAME

        and: 'the previous station list is replaced, not merged with the new one'
        def ordered = readBack.routeStations.sort { it.sequence }
        ordered.collect { it.stationAggregateId } ==
                [startStationAggregateId, middleStationAggregateId, otherStationAggregateId]
        ordered.collect { it.distanceFromStart } ==
                [ROUTE_DISTANCE_ZERO, ROUTE_DISTANCE_MIDDLE, ROUTE_DISTANCE_END]
    }

    def "updateRoute: unknown aggregate id"() {
        // Spec: plan.md §4 Route - UpdateRoute; Path A (aggregateLoadAndRegisterRead)
        when:
        routeService.updateRoute(new UpdateRouteCommand(
                unitOfWorkService.createUnitOfWork("updateRoute"), ServiceMapping.ROUTE.serviceName, NONEXISTENT_AGGREGATE_ID,
                new RouteDto(ROUTE_START_STATION_NAME, ROUTE_END_STATION_NAME,
                        twoStationRoute(ROUTE_START_STATION_NAME, ROUTE_END_STATION_NAME))))

        then:
        thrown(SimulatorException)
    }

    def "deleteRoute: the deleted route is no longer loadable"() {
        // Spec: plan.md §4 Route - DeleteRoute (soft delete)
        given:
        def routeAggregateId = createRoute(ROUTE_START_STATION_NAME, ROUTE_END_STATION_NAME)

        when:
        routeService.deleteRoute(new DeleteRouteCommand(
                unitOfWorkService.createUnitOfWork("deleteRoute"), ServiceMapping.ROUTE.serviceName, routeAggregateId))

        and: 'read back through a second, fresh UnitOfWork'
        routeService.getRouteById(new GetRouteByIdCommand(
                unitOfWorkService.createUnitOfWork("check"), ServiceMapping.ROUTE.serviceName, routeAggregateId))

        then:
        thrown(SimulatorException)
    }

    def "deleteRoute: unknown aggregate id"() {
        // Spec: plan.md §4 Route - DeleteRoute; Path A (aggregateLoadAndRegisterRead)
        when:
        routeService.deleteRoute(new DeleteRouteCommand(
                unitOfWorkService.createUnitOfWork("deleteRoute"), ServiceMapping.ROUTE.serviceName, NONEXISTENT_AGGREGATE_ID))

        then:
        thrown(SimulatorException)
    }

    @TestConfiguration
    static class LocalBeanConfiguration extends BeanConfigurationSagas {}
}
