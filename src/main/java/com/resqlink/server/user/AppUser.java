package com.resqlink.server.user;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderColumn;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
public class AppUser {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private String name;
	private int age;
	private String phone;
	private String passwordHash;
	private String address;
	private Instant createdAt;

	@OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
	@JoinColumn(name = "user_id", nullable = false)
	@OrderColumn(name = "position", nullable = false)
	private List<Guardian> guardians = new ArrayList<>();

	protected AppUser() {
	}

	AppUser(String phone, String passwordHash, Instant createdAt) {
		this.phone = phone;
		this.passwordHash = passwordHash;
		this.createdAt = createdAt;
	}

	/** null인 값은 그대로 둔다. */
	void update(String name, Integer age, String address, List<Guardian> guardians) {
		if (name != null) this.name = name.strip();
		if (age != null) this.age = age;
		if (address != null) this.address = address.strip();
		if (guardians != null) {
			this.guardians.clear();
			this.guardians.addAll(guardians);
		}
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public int getAge() {
		return age;
	}

	public String getPhone() {
		return phone;
	}

	String getPasswordHash() {
		return passwordHash;
	}

	public String getAddress() {
		return address;
	}

	public List<Guardian> getGuardians() {
		return guardians;
	}
}
