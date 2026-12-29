package com.resqlink.server.notification;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

	@Query("""
			select n from Notification n
			where n.status in (com.resqlink.server.notification.Notification.Status.PENDING,
			                   com.resqlink.server.notification.Notification.Status.SENT)
			  and n.nextAttemptAt <= :now
			order by n.status, n.nextAttemptAt""")
	List<Notification> findDue(Instant now, Limit limit);

	List<Notification> findByAlarmRef(Long alarmRef);
}
