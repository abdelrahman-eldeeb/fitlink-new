package com.example.fitlink.user.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.user.dto.UserDtos.TrainingHistoryEntry;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.CoachTrainingHistory;
import com.example.fitlink.user.repository.CoachTrainingHistoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

/**
 * Writes a coach's training history and derives experienceYears from it.
 *
 * Extracted from CoachServiceImpl so registration can use the same rules: a
 * coach now supplies their history at signup rather than typing a bare
 * experienceYears number, and both paths must derive the total identically or
 * search ranking would disagree with the profile a client is looking at.
 */
@Component
@RequiredArgsConstructor
public class CoachTrainingHistoryWriter {

    private final CoachTrainingHistoryRepository trainingHistoryRepository;
    private final GymRepository gymRepository;

    /** Replace-all: whatever is passed becomes the coach's entire history. */
    public void replace(CoachProfile coach, List<TrainingHistoryEntry> entries) {
        trainingHistoryRepository.deleteByCoachId(coach.getId());
        trainingHistoryRepository.flush();

        for (TrainingHistoryEntry e : entries) {
            if (e.startYear() == null || e.endYear() == null) {
                throw new IllegalArgumentException("Each place you trained needs a start and end year.");
            }
            if (e.endYear() < e.startYear()) {
                throw new IllegalArgumentException("An end year cannot be before its start year.");
            }
            boolean hasGym = e.gymId() != null;
            boolean hasName = e.gymName() != null && !e.gymName().isBlank();
            if (!hasGym && !hasName) {
                throw new IllegalArgumentException("Pick a gym from the list, or type where you trained.");
            }

            trainingHistoryRepository.save(CoachTrainingHistory.builder()
                    .coach(coach)
                    .gym(hasGym ? gymRepository.findById(e.gymId()).orElseThrow(
                            () -> new ResourceNotFoundException("Gym not found: " + e.gymId())) : null)
                    .gymName(hasGym ? null : e.gymName().trim())
                    .startYear(e.startYear())
                    .endYear(e.endYear())
                    .build());
        }
    }

    /** Recomputes from what is currently persisted for this coach. */
    public int recomputeExperienceYears(Long coachProfileId) {
        return computeExperienceYears(trainingHistoryRepository.findByCoachId(coachProfileId));
    }

    /**
     * Total years trained, with overlapping stints counted once.
     *
     * Two gyms worked simultaneously from 2021-2023 is two years of experience,
     * not four — summing each stint separately would let a coach inflate their
     * record simply by holding several jobs at once. Both stints still appear in
     * the profile; only the total is merged.
     */
    static int computeExperienceYears(List<CoachTrainingHistory> history) {
        if (history.isEmpty()) return 0;

        List<int[]> spans = history.stream()
                .map(h -> new int[]{ h.getStartYear(), h.getEndYear() })
                .sorted(Comparator.comparingInt(a -> a[0]))
                .toList();

        int total = 0;
        int currentStart = spans.get(0)[0];
        int currentEnd = spans.get(0)[1];
        for (int i = 1; i < spans.size(); i++) {
            int[] span = spans.get(i);
            if (span[0] <= currentEnd) {          // overlapping or touching — extend
                currentEnd = Math.max(currentEnd, span[1]);
            } else {                              // a genuine gap — bank the run
                total += currentEnd - currentStart;
                currentStart = span[0];
                currentEnd = span[1];
            }
        }
        return total + (currentEnd - currentStart);
    }
}
