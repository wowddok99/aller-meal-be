package com.allermeal.application.student;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.allermeal.application.port.out.AllergenRepository;
import com.allermeal.application.port.out.NotificationRequestRepository;
import com.allermeal.application.port.out.StudentProfileRepository;
import com.allermeal.domain.allergen.Allergen;
import com.allermeal.domain.school.SchoolId;
import com.allermeal.domain.student.StudentAllergenStatus;
import com.allermeal.domain.student.StudentProfile;
import com.allermeal.domain.user.UserId;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

final class StudentAllergenServiceTest {
	private static final Instant NOW = Instant.parse("2026-11-18T00:00:00Z");
	private final UserId owner = new UserId(UUID.randomUUID());
	private final StudentProfile profile = StudentProfile.create(owner, new SchoolId(UUID.randomUUID()), NOW);
	private final StudentProfileService profiles = mock(StudentProfileService.class);
	private final StudentProfileRepository repository = mock(StudentProfileRepository.class);
	private final AllergenRepository allergens = mock(AllergenRepository.class);
	private final NotificationRequestRepository notifications = mock(NotificationRequestRepository.class);
	private final StudentAllergenService service = new StudentAllergenService(profiles, repository, allergens,
		notifications, Clock.fixed(NOW.plusSeconds(60), ZoneOffset.UTC));

	@Test void initialUnsetHasNoDecisionTimeAndNoneIsExplicit() {
		when(profiles.findAllergenSnapshot(owner, 0)).thenReturn(new StudentAllergenSnapshot(profile, List.of()));
		StudentAllergenResult initial = service.find(owner, 0);
		assertEquals(StudentAllergenStatus.UNSET, initial.status());
		assertEquals(List.of(), initial.allergenCodes());
		assertNull(initial.updatedAt());
		when(profiles.lockSaved(owner, 0)).thenReturn(profile);
		when(repository.findAllergenCodes(profile)).thenReturn(List.of());
		StudentProfile none = new StudentProfile(profile.id(), owner, profile.schoolId(), StudentAllergenStatus.NONE,
			1, 1, NOW.plusSeconds(60), NOW, NOW.plusSeconds(60));
		when(repository.replaceAllergens(profile, StudentAllergenStatus.NONE, List.of(), NOW.plusSeconds(60))).thenReturn(none);
		StudentAllergenResult saved = service.replace(owner, 0, StudentAllergenStatus.NONE, List.of());
		assertEquals(StudentAllergenStatus.NONE, saved.status());
		assertEquals(NOW.plusSeconds(60), saved.updatedAt());
	}

	@Test void selectedCodesAreValidatedSortedAndDuplicateSelectionRejected() {
		when(profiles.lockSaved(owner, 0)).thenReturn(profile);
		when(repository.findAllergenCodes(profile)).thenReturn(List.of());
		when(allergens.findAll()).thenReturn(List.of(new Allergen(1, "난류"), new Allergen(2, "우유")));
		StudentProfile selected = new StudentProfile(profile.id(), owner, profile.schoolId(), StudentAllergenStatus.SET,
			1, 1, NOW.plusSeconds(60), NOW, NOW.plusSeconds(60));
		when(repository.replaceAllergens(profile, StudentAllergenStatus.SET, List.of(1, 2), NOW.plusSeconds(60)))
			.thenReturn(selected);
		assertEquals(List.of(1, 2), service.replace(owner, 0, StudentAllergenStatus.SET, List.of(2, 1)).allergenCodes());
		for (List<Integer> invalid : List.<List<Integer>>of(List.of(), List.of(1, 1), List.of(3), List.of(-1))) {
			assertThrows(InvalidStudentAllergenRequestException.class,
				() -> service.replace(owner, 0, StudentAllergenStatus.SET, invalid));
		}
		assertThrows(InvalidStudentAllergenRequestException.class,
			() -> service.replace(owner, 0, StudentAllergenStatus.NONE, List.of(1)));
		assertThrows(InvalidStudentAllergenRequestException.class,
			() -> service.replace(owner, 0, StudentAllergenStatus.UNSET, List.of(1)));
		assertThrows(InvalidStudentAllergenRequestException.class,
			() -> service.replace(owner, 0, null, List.of()));
		verify(repository, times(1)).replaceAllergens(any(), any(), any(), any());
	}

	@Test void sameDecisionDoesNotAdvanceContextVersion() {
		StudentProfile none = new StudentProfile(profile.id(), owner, profile.schoolId(), StudentAllergenStatus.NONE,
			2, 2, NOW, NOW, NOW);
		when(profiles.lockSaved(owner, 0)).thenReturn(none);
		when(repository.findAllergenCodes(none)).thenReturn(List.of());
		when(allergens.findAll()).thenReturn(List.of(new Allergen(2, "우유")));
		assertEquals(NOW, service.replace(owner, 0, StudentAllergenStatus.NONE, List.of()).updatedAt());
		verify(repository, never()).replaceAllergens(any(), any(), any(), any());
	}
}
