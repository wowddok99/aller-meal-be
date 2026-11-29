package com.allermeal.application.port.out;

import com.allermeal.application.port.out.result.ChildAllergenSetupResult;
import com.allermeal.domain.child.ChildProfileId;
import com.allermeal.domain.user.UserId;
import java.util.List;
import java.util.Optional;

public interface ChildAllergenRepository {

	boolean replaceAll(UserId ownerId, ChildProfileId childProfileId, List<Integer> allergenCodes);

	Optional<ChildAllergenSetupResult> find(UserId ownerId, ChildProfileId childProfileId);

	List<Integer> findAllergenCodes(UserId ownerId, ChildProfileId childProfileId);
}
