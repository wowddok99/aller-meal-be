package com.allermeal.application.student;

import com.allermeal.application.notification.InvalidNotificationHistoryRequestException;
import com.allermeal.application.notification.NotificationHistoryResult;
import com.allermeal.application.port.out.NotificationRequestRepository;
import com.allermeal.domain.child.ChildProfileId;
import com.allermeal.domain.student.StudentProfile;
import com.allermeal.domain.user.UserId;
import org.springframework.transaction.annotation.Transactional;

public class StudentNotificationHistoryService {
	private final StudentProfileService profiles;
	private final NotificationRequestRepository requests;

	public StudentNotificationHistoryService(StudentProfileService profiles, NotificationRequestRepository requests) {
		this.profiles = profiles;
		this.requests = requests;
	}

	@Transactional
	public NotificationHistoryResult find(UserId ownerId, long sessionVersion, int page, int pageSize) {
		if (page < 1 || pageSize < 1 || pageSize > 100
			|| (long) page > ((long) Integer.MAX_VALUE / pageSize) + 1)
			throw new InvalidNotificationHistoryRequestException();
		StudentProfile profile = profiles.findSaved(ownerId, sessionVersion);
		return requests.findHistoryByStudent(ownerId, new ChildProfileId(profile.id()), page, pageSize);
	}
}
