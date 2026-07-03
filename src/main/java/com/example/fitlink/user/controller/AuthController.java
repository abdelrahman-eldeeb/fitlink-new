package com.example.fitlink.user.controller;

import com.example.fitlink.user.dto.UserDtos.LoginRequest;
import com.example.fitlink.user.dto.UserDtos.PasswordLoginRequest;
import com.example.fitlink.user.dto.UserDtos.CreateAdminRequest;
import com.example.fitlink.user.dto.UserDtos.RegisterClientRequest;
import com.example.fitlink.user.dto.UserDtos.RegisterCoachRequest;
import com.example.fitlink.user.dto.UserDtos.UserResponse;
import com.example.fitlink.user.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * @RestController = @Controller + @ResponseBody: every method's return
 * value gets serialized straight to JSON (no separate view templates).
 * @RequestMapping("/api/auth") prefixes every endpoint in this class with
 * that path, so @PostMapping("/register/client") below actually means
 * POST /api/auth/register/client.
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    /** US-01a. @RequestBody deserializes the incoming JSON into a
     *  RegisterClientRequest record automatically (Jackson, pulled in by
     *  spring-boot-starter-web, handles this). */
    @PostMapping("/register/client")
    public ResponseEntity<UserResponse> registerClient(@RequestBody RegisterClientRequest request) {
        // 201 Created is the correct status for "a new resource now exists" -
        // not 200, which implies "here's something that already existed."
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.registerClient(request));
    }

    /** US-01b */
    @PostMapping("/register/coach")
    public ResponseEntity<UserResponse> registerCoach(@RequestBody RegisterCoachRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.registerCoach(request));
    }

    /** Returning-user sign-in for any role (client, coach, gym manager,
     *  admin) - frontend calls this with whatever googleId the OAuth flow
     *  returned. 404 (via ResourceNotFoundException) means "not registered
     *  yet," which the frontend should treat as "go to registration." */
    @PostMapping("/login")
    public ResponseEntity<UserResponse> login(@RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request.googleId()));
    }

    /** The email+password alternative to login() above - same idea, just a
     *  different lookup key when the account isn't using Google. */
    @PostMapping("/login/password")
    public ResponseEntity<UserResponse> loginWithPassword(@RequestBody PasswordLoginRequest request) {
        return ResponseEntity.ok(authService.loginWithPassword(request.email(), request.password()));
    }

    /** Admin-only endpoint to create another admin account directly.
     *  No approval flow, no DOB/gender required - just email + password. */
    @PostMapping("/admin/admins")
    public ResponseEntity<UserResponse> createAdmin(@RequestBody CreateAdminRequest request) {
        return ResponseEntity.ok(authService.createAdmin(request));
    }
}
