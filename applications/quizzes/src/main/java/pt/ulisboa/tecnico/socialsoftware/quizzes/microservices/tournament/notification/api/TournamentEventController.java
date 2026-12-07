package pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.tournament.notification.api;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventPoller;
import pt.ulisboa.tecnico.socialsoftware.quizzes.events.AnonymizeStudentEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzes.events.UpdateStudentNameEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzes.events.UpdateTopicEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.tournament.aggregate.Tournament;

@RestController
public class TournamentEventController {
    @Autowired
    private EventPoller eventPoller;

    @PostMapping("/events/topic/update")
    public void processUpdateTopic() {
        eventPoller.poll(Tournament.class, UpdateTopicEvent.class);
    }

    @PostMapping(value = "/tournament/process/anonymize")
    public void processAnonymize() {
        eventPoller.poll(Tournament.class, AnonymizeStudentEvent.class);
    }

    @PostMapping(value = "/tournament/process/updateExecutionStudentName")
    public void processUpdateExecutionName() {
        eventPoller.poll(Tournament.class, UpdateStudentNameEvent.class);
    }
}
