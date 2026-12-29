package com.resqlink.server.alarm;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AlarmRepository extends JpaRepository<Alarm, Long> {

	Optional<Alarm> findFirstByDeviceIdAndAlarmIdOrderByIdDesc(String deviceId, String alarmId);

	boolean existsByDeviceIdAndAlarmIdAndDetectedAt(String deviceId, String alarmId, Instant detectedAt);

	boolean existsByDeviceIdAndStatusAndClosedAtAfter(String deviceId, Alarm.Status status, Instant after);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from Alarm a where a.id = :id")
	Optional<Alarm> findForUpdate(Long id);

	@Query("select a from Alarm a where a.status = 'WAITING' and a.deadlineAt <= :now order by a.deadlineAt")
	List<Alarm> findExpired(Instant now);
}
