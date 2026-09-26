package pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.contacts.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.contacts.CreateContactsCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.contacts.DeleteContactsCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.contacts.GetContactsByAccountCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.contacts.GetContactsByIdCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.commands.contacts.UpdateContactsCommand;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.contacts.aggregate.Contacts;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.contacts.aggregate.ContactsCustomRepository;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.contacts.aggregate.ContactsDto;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.contacts.aggregate.ContactsFactory;
import pt.ulisboa.tecnico.socialsoftware.trainticket.microservices.contacts.aggregate.ContactsRepository;

import java.util.ArrayList;
import java.util.List;

@Service
public class ContactsService {
    @Autowired
    private AggregateIdGeneratorService aggregateIdGeneratorService;

    @Autowired
    private ContactsFactory contactsFactory;

    private final ContactsRepository contactsRepository;
    private final ContactsCustomRepository contactsCustomRepository;
    private final UnitOfWorkService unitOfWorkService;

    public ContactsService(UnitOfWorkService unitOfWorkService,
                           ContactsRepository contactsRepository,
                           ContactsCustomRepository contactsCustomRepository) {
        this.unitOfWorkService = unitOfWorkService;
        this.contactsRepository = contactsRepository;
        this.contactsCustomRepository = contactsCustomRepository;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public ContactsDto getContactsById(GetContactsByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return contactsFactory.createContactsDto(
                (Contacts) unitOfWorkService.aggregateLoadAndRegisterRead(command.getContactsAggregateId(), unitOfWork));
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<ContactsDto> getContactsByAccount(GetContactsByAccountCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        List<ContactsDto> contactsDtos = new ArrayList<>();
        for (Contacts contacts : contactsCustomRepository.findAllLatestActiveByAccount(command.getUserAggregateId())) {
            contactsDtos.add(contactsFactory.createContactsDto(
                    (Contacts) unitOfWorkService.aggregateLoadAndRegisterRead(
                            contacts.getAggregateId(), unitOfWork)));
        }
        return contactsDtos;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public ContactsDto createContacts(CreateContactsCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();
        Contacts contacts = contactsFactory.createContacts(aggregateId, command.getContactsDto());

        unitOfWorkService.registerChanged(contacts, unitOfWork);
        return contactsFactory.createContactsDto(contacts);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateContacts(UpdateContactsCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        ContactsDto contactsDto = command.getContactsDto();
        Contacts oldContacts = (Contacts) unitOfWorkService.aggregateLoadAndRegisterRead(
                command.getContactsAggregateId(), unitOfWork);
        Contacts newContacts = contactsFactory.createContactsCopy(oldContacts);
        newContacts.setName(contactsDto.getName());
        newContacts.setDocumentType(contactsDto.getDocumentType());
        newContacts.setDocumentNumber(contactsDto.getDocumentNumber());
        newContacts.setPhoneNumber(contactsDto.getPhoneNumber());

        unitOfWorkService.registerChanged(newContacts, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void deleteContacts(DeleteContactsCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Contacts oldContacts = (Contacts) unitOfWorkService.aggregateLoadAndRegisterRead(
                command.getContactsAggregateId(), unitOfWork);
        Contacts newContacts = contactsFactory.createContactsCopy(oldContacts);
        newContacts.remove();

        unitOfWorkService.registerChanged(newContacts, unitOfWork);
    }
}
