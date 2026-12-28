package edu.tmu.group67.scrum_development.productbacklog.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.tmu.group67.scrum_development.enums.Status;
import edu.tmu.group67.scrum_development.productbacklog.model.entity.BacklogItemEntity;
import edu.tmu.group67.scrum_development.productbacklog.repository.BacklogItemRepository;
import edu.tmu.group67.scrum_development.sprintbacklog.repository.SprintBacklogItemRepository;
import lombok.RequiredArgsConstructor;
import lombok.NonNull;

@Service
@RequiredArgsConstructor
public class BacklogItemService {

    private final BacklogItemRepository backlogItemRepository;
    private final SprintBacklogItemRepository sprintBacklogItemRepository;

    public BacklogItemEntity createBacklogItem(@NonNull BacklogItemEntity item){
        requireValidEffort(item.getEffort());
        return backlogItemRepository.save(item);
    }

    public BacklogItemEntity updateBacklogItem(@NonNull Long id, @NonNull BacklogItemEntity updatedItem){
        BacklogItemEntity existingItem = backlogItemRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Backlog item not found with id: " + id));

        if (existingItem.getStatus() != Status.PLANNED) {
            throw new RuntimeException("Only PLANNED items can be modified");
        }
        boolean inRunningSprint = sprintBacklogItemRepository.findByBacklogItemId_Id(id).stream()
                .anyMatch(i -> i.getSprintId().isApproved() && i.getSprintId().getStatus() == Status.ACTIVE);
        if (inRunningSprint) {
            throw new RuntimeException("This item is locked because it is in an approved sprint");
        }
        requireValidEffort(updatedItem.getEffort());

        existingItem.setTitle(updatedItem.getTitle());
        existingItem.setRequirements(updatedItem.getRequirements());
        existingItem.setStory(updatedItem.getStory());
        existingItem.setEffort(updatedItem.getEffort());
        existingItem.setPriority(updatedItem.getPriority());
        existingItem.setStatus(updatedItem.getStatus());
        existingItem.setRisk(updatedItem.getRisk());
        existingItem.setUpdateddAt(LocalDateTime.now());

        return backlogItemRepository.save(existingItem);
    }

    @Transactional
    public void deleteBacklogItem(@NonNull Long id){
        BacklogItemEntity item = backlogItemRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Backlog item not found with id: " + id));

        if (item.getStatus() != Status.PLANNED) {
            throw new RuntimeException("Only PLANNED items can be deleted");
        }

        // Deleting would also erase it from that sprint's history and report
        boolean inApprovedSprint = sprintBacklogItemRepository.findByBacklogItemId_Id(id).stream()
                .anyMatch(i -> i.getSprintId().isApproved());
        if (inApprovedSprint) {
            throw new RuntimeException("This item cannot be deleted because it is in an approved sprint");
        }

        // Remove any sprint backlog references before deleting
        sprintBacklogItemRepository.deleteAll(
            sprintBacklogItemRepository.findByBacklogItemId_Id(id)
        );

        backlogItemRepository.deleteById(id);
    }

    public BacklogItemEntity getBacklogItem(@NonNull Long id){
        return backlogItemRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Backlog item not found with id: " + id));
    }

    private void requireValidEffort(int effort) {
        if (effort < 0) {
            throw new RuntimeException("Effort cannot be negative");
        }
    }

    public List<BacklogItemEntity> getAllBacklogItems(){
        return backlogItemRepository.findAll();
    }
}
