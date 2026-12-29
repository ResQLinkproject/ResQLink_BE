package com.resqlink.server.user;

import com.resqlink.server.common.ApiException;
import com.resqlink.server.common.ErrorCode;
import com.resqlink.server.security.TokenService;
import com.resqlink.server.user.UserDtos.GuardianDto;
import com.resqlink.server.user.UserDtos.LoginRequest;
import com.resqlink.server.user.UserDtos.RegisterRequest;
import com.resqlink.server.user.UserDtos.SessionResponse;
import com.resqlink.server.user.UserDtos.UpdateRequest;
import com.resqlink.server.user.UserDtos.UserData;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class UserService {

	/** BCrypt는 72바이트 뒤를 다루지 못한다. */
	private static final int MAX_PASSWORD_BYTES = 72;

	private final UserRepository users;
	private final PasswordEncoder passwords;
	private final TokenService tokens;
	private final LoginGuard guard;
	private final Clock clock;
	private final String unknownUserHash;

	UserService(UserRepository users, PasswordEncoder passwords, TokenService tokens, LoginGuard guard, Clock clock) {
		this.users = users;
		this.passwords = passwords;
		this.tokens = tokens;
		this.guard = guard;
		this.clock = clock;
		this.unknownUserHash = passwords.encode("unknown-user");
	}

	SessionResponse register(RegisterRequest request) {
		if (request.password().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
			throw new ApiException(ErrorCode.INVALID_REQUEST, "비밀번호가 너무 깁니다.");
		}
		String phone = PhoneNumbers.digits(request.phoneNumber());
		if (users.existsByPhone(phone)) throw new ApiException(ErrorCode.USER_ALREADY_EXISTS);
		var user = new AppUser(phone, passwords.encode(request.password()), clock.instant());
		user.update(request.name(), request.age(), request.address(), toGuardians(request.guardians()));
		try {
			users.saveAndFlush(user);
		}
		catch (DataIntegrityViolationException e) {
			// 같은 번호로 동시에 가입한 경우
			throw new ApiException(ErrorCode.USER_ALREADY_EXISTS);
		}
		return session(user, "사용자 및 보호자 정보가 등록되었습니다.");
	}

	SessionResponse login(LoginRequest request) {
		String phone = PhoneNumbers.digits(request.phoneNumber());
		guard.attempt(phone);
		var user = users.findByPhone(phone).orElse(null);
		// 없는 번호여도 똑같이 계산해, 걸린 시간으로 가입 여부를 알 수 없게 한다
		boolean matches = passwords.matches(request.password(), user == null ? unknownUserHash : user.getPasswordHash());
		if (user == null || !matches) {
			throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
		}
		guard.succeeded(phone);
		return session(user, "로그인되었습니다.");
	}

	@Transactional(readOnly = true)
	UserData get(long id) {
		var user = find(id);
		var guardians = user.getGuardians().stream()
				.map(g -> new GuardianDto(g.getName(), PhoneNumbers.format(g.getPhone()), g.getRelationship())).toList();
		return new UserData(publicId(user), user.getName(), user.getAge(), PhoneNumbers.format(user.getPhone()),
				user.getAddress(), guardians);
	}

	@Transactional
	void update(long id, UpdateRequest request) {
		find(id).update(request.name(), request.age(), request.address(),
				request.guardians() == null ? null : toGuardians(request.guardians()));
	}

	private AppUser find(long id) {
		return users.findById(id).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
	}

	private SessionResponse session(AppUser user, String message) {
		return new SessionResponse(true, message, publicId(user), tokens.issue(user.getId()));
	}

	private static String publicId(AppUser user) {
		return "USER-%03d".formatted(user.getId());
	}

	private static List<Guardian> toGuardians(List<GuardianDto> dtos) {
		var guardians = dtos.stream()
				.map(g -> new Guardian(g.name().strip(), PhoneNumbers.digits(g.phoneNumber()), g.relationship().strip()))
				.toList();
		if (guardians.stream().map(Guardian::getPhone).distinct().count() != guardians.size()) {
			throw new ApiException(ErrorCode.INVALID_REQUEST, "같은 전화번호의 보호자가 있습니다.");
		}
		return guardians;
	}
}
