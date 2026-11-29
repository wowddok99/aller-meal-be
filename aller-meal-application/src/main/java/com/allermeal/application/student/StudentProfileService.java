package com.allermeal.application.student;

import com.allermeal.application.auth.AccountSuspendedException;
import com.allermeal.application.auth.EmailNotVerifiedException;
import com.allermeal.application.auth.UnauthorizedAccessException;
import com.allermeal.application.port.out.AccountProfileRepository;
import com.allermeal.application.port.out.SchoolCollectionSubscriptionRepository;
import com.allermeal.application.port.out.SchoolRepository;
import com.allermeal.application.port.out.StudentProfileRepository;
import com.allermeal.application.port.out.NotificationRequestRepository;
import com.allermeal.application.port.out.command.RegisterSchoolCollectionSubscriptionCommand;
import com.allermeal.application.port.out.command.UnregisterSchoolCollectionSubscriptionCommand;
import com.allermeal.application.port.out.result.AccountProfileDataResult;
import com.allermeal.application.school.SchoolNotFoundException;
import com.allermeal.domain.school.School;
import com.allermeal.domain.school.SchoolId;
import com.allermeal.domain.child.ChildProfileId;
import com.allermeal.domain.student.StudentProfile;
import com.allermeal.domain.user.EmailVerificationStatus;
import com.allermeal.domain.user.UserId;
import com.allermeal.domain.user.UserStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.transaction.annotation.Transactional;

public class StudentProfileService {
	private final AccountProfileRepository accounts;
	private final StudentProfileRepository profiles;
	private final SchoolRepository schools;
	private final SchoolCollectionSubscriptionRepository subscriptions;
	private final NotificationRequestRepository notifications;
	private final Clock clock;

	public StudentProfileService(AccountProfileRepository accounts, StudentProfileRepository profiles,
		SchoolRepository schools, SchoolCollectionSubscriptionRepository subscriptions,
		NotificationRequestRepository notifications, Clock clock) {
		this.accounts = accounts;
		this.profiles = profiles;
		this.schools = schools;
		this.subscriptions = subscriptions;
		this.notifications = notifications;
		this.clock = clock;
	}

	@Transactional
	public StudentProfileResult find(UserId ownerId, long sessionVersion) {
		requireStudent(ownerId, sessionVersion);
		return profiles.findByOwnerId(ownerId).map(this::result).orElse(new StudentProfileResult(null, null));
	}

	@Transactional
	public StudentProfile findSaved(UserId ownerId, long sessionVersion) {
		requireStudent(ownerId, sessionVersion);
		return profiles.findByOwnerId(ownerId).orElseThrow(StudentSchoolNotSetException::new);
	}

	@Transactional
	public StudentAllergenSnapshot findAllergenSnapshot(UserId ownerId, long sessionVersion) {
		requireStudent(ownerId, sessionVersion);
		StudentProfile profile = profiles.findByOwnerId(ownerId).orElseThrow(StudentSchoolNotSetException::new);
		return new StudentAllergenSnapshot(profile, profiles.findAllergenCodes(profile));
	}

	@Transactional
	public StudentProfile lockSaved(UserId ownerId, long sessionVersion) {
		requireStudent(ownerId, sessionVersion);
		return profiles.findByOwnerIdForUpdate(ownerId).orElseThrow(StudentSchoolNotSetException::new);
	}

	@Transactional
	public StudentProfileResult saveSchool(UserId ownerId, long sessionVersion, SchoolId schoolId) {
		requireStudent(ownerId, sessionVersion);
		School school = schools.findById(schoolId).orElseThrow(SchoolNotFoundException::new);
		StudentProfile current = profiles.findByOwnerIdForUpdate(ownerId).orElse(null);
		if (current != null && current.schoolId().equals(schoolId)) return new StudentProfileResult(school, current.version());
		Instant changedAt = clock.instant();
		StudentProfile saved = current == null ? profiles.insert(StudentProfile.create(ownerId, schoolId, changedAt))
			: profiles.replaceSchool(current, schoolId, changedAt);
		if (current != null) {
			notifications.cancelPendingForStudentProfile(ownerId, new ChildProfileId(current.id()), changedAt);
			subscriptions.unregisterChild(new UnregisterSchoolCollectionSubscriptionCommand(
				current.schoolId(), changedAt, changedAt.plus(Duration.ofDays(30))));
		}
		subscriptions.registerChild(new RegisterSchoolCollectionSubscriptionCommand(schoolId, changedAt));
		return new StudentProfileResult(school, saved.version());
	}

	private void requireStudent(UserId ownerId, long sessionVersion) {
		AccountProfileDataResult account = accounts.findForUpdate(ownerId).orElseThrow(UnauthorizedAccessException::new);
		if (account.status() == UserStatus.SUSPENDED) throw new AccountSuspendedException();
		if (account.personalDataDeleted() || account.sessionVersion() != sessionVersion) throw new UnauthorizedAccessException();
		if (account.status() == UserStatus.WITHDRAWAL_PENDING && account.withdrawalDueAt() != null
			&& clock.instant().isBefore(account.withdrawalDueAt())) throw new StudentWithdrawalPendingException();
		if (account.status() != UserStatus.ACTIVE) throw new UnauthorizedAccessException();
		if (account.emailVerificationStatus() != EmailVerificationStatus.VERIFIED) throw new EmailNotVerifiedException();
		if (!"STUDENT".equals(account.usageType())) throw new StudentAccessException();
	}

	private StudentProfileResult result(StudentProfile profile) {
		return new StudentProfileResult(schools.findById(profile.schoolId()).orElseThrow(SchoolNotFoundException::new), profile.version());
	}
}
