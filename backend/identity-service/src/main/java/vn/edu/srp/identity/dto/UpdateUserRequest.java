package vn.edu.srp.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Cap nhat mot phan: truong nao null thi giu nguyen.
 *
 * <p>Dung {@code Boolean}/{@code List} thay vi kieu nguyen thuy de phan biet "khong gui"
 * voi "gui gia tri false / danh sach rong". Khoa hay mo khoa tai khoan cung di qua day
 * bang {@code enabled}.
 */
public record UpdateUserRequest(
        @Size(max = 100) String fullName,
        @Email @Size(max = 150) String email,
        List<String> roles,
        Boolean enabled,
        @Size(min = 8) String password,
        Boolean aiAgentEnabled) {
}
