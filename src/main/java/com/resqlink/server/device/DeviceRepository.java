package com.resqlink.server.device;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface DeviceRepository extends JpaRepository<Device, String> {

	List<Device> findByUserIdOrderByCreatedAt(Long userId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select d from Device d where d.id = :id")
	Optional<Device> findForUpdate(String id);

	@Query("select d.id from Device d where d.connected = true and d.lastSeenAt < :before")
	List<String> findSilentSince(Instant before);
}
