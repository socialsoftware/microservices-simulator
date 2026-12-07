package pt.ulisboa.tecnico.socialsoftware.ms.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@EnableScheduling
@RequestMapping("/scheduler")
public class EnableDisableEventsController {
    private static final Logger logger = LoggerFactory.getLogger(EnableDisableEventsController.class);

    @Autowired
    private EventPollingScheduler eventPollingScheduler;

    @GetMapping("/start")
    public String startSchedule() {
        logger.info("EnableDisableEventsController: startSchedule() called");
        eventPollingScheduler.start();
        return "OK";
    }

    @GetMapping("/stop")
    public String stopSchedule() {
        logger.info("EnableDisableEventsController: stopSchedule() called");
        eventPollingScheduler.stop();
        return "OK";
    }
}
