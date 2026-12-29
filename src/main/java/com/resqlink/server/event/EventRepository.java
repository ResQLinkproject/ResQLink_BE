package com.resqlink.server.event;

import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventRepository extends JpaRepository<DeviceEvent, Long> {

	List<DeviceEvent> findByDeviceIdAndUserIdAndIdLessThanOrderByIdDesc(String deviceId, Long userId, Long before,
			Limit limit);
}
