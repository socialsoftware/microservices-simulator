package pt.ulisboa.tecnico.socialsoftware.ms.transaction.causal.unitOfWork.command;

import pt.ulisboa.tecnico.socialsoftware.ms.messaging.Command;

public class GetConcurrentAggregateCommand extends Command {

    private Long version;
    private String aggregateType;

    public GetConcurrentAggregateCommand(Integer aggregateId, String serviceName, Long version, String aggregateType) {
        super(null, serviceName, aggregateId);
        this.version = version;
        this.aggregateType = aggregateType;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public String getAggregateType() {
        return aggregateType;
    }

    public void setAggregateType(String aggregateType) {
        this.aggregateType = aggregateType;
    }
}