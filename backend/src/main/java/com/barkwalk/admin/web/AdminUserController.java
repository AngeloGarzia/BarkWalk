package com.barkwalk.admin.web;

import com.barkwalk.admin.dto.AdminDtos.AdminUserResponse;
import com.barkwalk.admin.dto.AdminDtos.UserRolesUpdateRequest;
import com.barkwalk.admin.service.AdminUserService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {
    private final AdminUserService adminUserService;

    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    @GetMapping
    public List<AdminUserResponse> search(@RequestParam(name = "q", defaultValue = "") String query) {
        return adminUserService.search(query);
    }

    @PutMapping("/{id}/roles")
    public AdminUserResponse updateRoles(
            @PathVariable Long id, @Valid @RequestBody UserRolesUpdateRequest request) {
        return adminUserService.updateRoles(id, request.roles());
    }
}
