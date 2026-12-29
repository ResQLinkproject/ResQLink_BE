package com.resqlink.server.user;

import com.resqlink.server.common.ApiException;
import com.resqlink.server.common.ErrorCode;
import com.resqlink.server.user.UserDtos.LoginRequest;
import com.resqlink.server.user.UserDtos.MessageResponse;
import com.resqlink.server.user.UserDtos.RegisterRequest;
import com.resqlink.server.user.UserDtos.SessionResponse;
import com.resqlink.server.user.UserDtos.UpdateRequest;
import com.resqlink.server.user.UserDtos.UserResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class UserController {

	private final UserService users;

	UserController(UserService users) {
		this.users = users;
	}

	@PostMapping("/users")
	@ResponseStatus(HttpStatus.CREATED)
	SessionResponse register(@Valid @RequestBody RegisterRequest request) {
		return users.register(request);
	}

	@PostMapping("/auth/login")
	SessionResponse login(@Valid @RequestBody LoginRequest request) {
		return users.login(request);
	}

	@GetMapping("/users/{userId}")
	UserResponse get(@PathVariable String userId, @AuthenticationPrincipal Jwt token) {
		return new UserResponse(true, "사용자 및 보호자 정보가 조회되었습니다.", users.get(own(userId, token)));
	}

	@PatchMapping("/users/{userId}")
	MessageResponse update(@PathVariable String userId, @AuthenticationPrincipal Jwt token,
			@Valid @RequestBody UpdateRequest request) {
		users.update(own(userId, token), request);
		return new MessageResponse(true, "사용자 및 보호자 정보가 수정되었습니다.");
	}

	private static long own(String userId, Jwt token) {
		long id = Long.parseLong(token.getSubject());
		if (!userId.equals("USER-%03d".formatted(id))) throw new ApiException(ErrorCode.FORBIDDEN);
		return id;
	}
}
