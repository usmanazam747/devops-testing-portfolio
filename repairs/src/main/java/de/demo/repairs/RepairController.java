package de.demo.repairs;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Which role may call which path is set in {@link SecurityConfig}. */
@RestController
@RequestMapping("/api/repairs")
class RepairController {

    record NewRepair(@NotBlank @Size(max = 50) String unit, @NotBlank @Size(max = 500) String description) {}

    record Quote(
            @NotBlank @Size(max = 100) String contractor,
            @NotNull @Positive @Digits(integer = 8, fraction = 2) BigDecimal amount) {}

    private final RepairRepository repairs;

    RepairController(RepairRepository repairs) {
        this.repairs = repairs;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Repair report(@Valid @RequestBody NewRepair body, Authentication user) {
        return repairs.save(new Repair(body.unit(), body.description(), user.getName()));
    }

    @GetMapping
    List<Repair> list(Authentication user) {
        return isStaff(user) ? repairs.findAllByOrderById() : repairs.findByReportedByOrderById(user.getName());
    }

    @GetMapping("/{id}")
    Repair get(@PathVariable long id, Authentication user) {
        // Someone else's order looks exactly like one that does not exist.
        return repairs.findById(id)
                .filter(r -> isStaff(user) || r.getReportedBy().equals(user.getName()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @PostMapping("/{id}/quote")
    Repair quote(@PathVariable long id, @Valid @RequestBody Quote body, Authentication user) {
        return change(id, user, r -> r.quote(body.contractor(), body.amount()));
    }

    @PostMapping("/{id}/approve")
    Repair approve(@PathVariable long id, Authentication user) {
        return change(id, user, r -> r.approve(user.getName(), has(user, "owner")));
    }

    @PostMapping("/{id}/complete")
    Repair complete(@PathVariable long id, Authentication user) {
        return change(id, user, Repair::complete);
    }

    private Repair change(long id, Authentication user, Consumer<Repair> step) {
        Repair repair = get(id, user);
        step.accept(repair);
        return repairs.save(repair);
    }

    private static boolean isStaff(Authentication user) {
        return has(user, "manager") || has(user, "owner");
    }

    private static boolean has(Authentication user, String role) {
        return user.getAuthorities().stream().anyMatch(a -> ("ROLE_" + role).equals(a.getAuthority()));
    }

    @ExceptionHandler(Repair.OwnerApprovalRequired.class)
    ResponseEntity<Map<String, String>> ownerNeeded(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(Repair.WrongStatus.class)
    ResponseEntity<Map<String, String>> wrongStatus(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<Map<String, String>> changedMeanwhile() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "someone else changed this order"));
    }
}
