package pt.ulisboa.tecnico.socialsoftware.rt.plan.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PlanDocumentRepository extends JpaRepository<PlanDocumentEntity, String> {

    List<PlanDocumentEntity> findAllByOrderByCreatedAtDesc();
}
