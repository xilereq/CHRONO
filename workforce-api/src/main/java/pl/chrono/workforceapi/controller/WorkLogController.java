package pl.chrono.workforceapi.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.chrono.dbmanager.model.enums.WorkLocationType;
import pl.chrono.timemanager.api.I_WorkLogService;
import pl.chrono.timemanager.dto.request.StartWorkRequest;
import pl.chrono.timemanager.dto.response.WorkLogDto;
import pl.chrono.timemanager.dto.response.WorkStats;
import pl.chrono.usermanager.service.AuthService;

@RestController
@RequestMapping("/api/work-log")
@Tag(name = "Work log", description = "Clock-in, clock-out, breaks and worked time")
public class WorkLogController extends BaseController {
  private final I_WorkLogService workLogService;

  public WorkLogController(AuthService authService, I_WorkLogService workLogService) {
    super(authService);
    this.workLogService = workLogService;
  }

  @GetMapping("/by-date")
  public ResponseEntity<List<WorkLogDto>> getWorkLogsByDate(
      @RequestHeader("Authorization") String token,
      @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {

    return ResponseEntity.ok(workLogService.getWorkLogsByDate(extractId(token), date));
  }

  @GetMapping("/status")
  public ResponseEntity<Boolean> isWorking(@RequestHeader("Authorization") String token) {
    return ResponseEntity.ok(workLogService.isUserWorking(extractId(token)));
  }

  @PostMapping("/start")
  public ResponseEntity<WorkLogDto> startWork(
      @RequestHeader("Authorization") String token,
      @RequestBody(required = false) StartWorkRequest request) {

    WorkLocationType type = (request != null) ? request.locationType() : null;

    return new ResponseEntity<>(workLogService.startWork(extractId(token), type), HttpStatus.CREATED);
  }

  @PostMapping("/end")
  public ResponseEntity<WorkLogDto> endWork(@RequestHeader("Authorization") String token) {
    return ResponseEntity.ok(workLogService.endWork(extractId(token)));
  }

  @GetMapping("/active-time")
  public ResponseEntity<String> getActiveDuration(@RequestHeader("Authorization") String token) {
    return ResponseEntity.ok(workLogService.getActiveWorkTime(extractId(token)));
  }

  @GetMapping("/monthly-stats")
  public ResponseEntity<WorkStats> getMonthlyStats(@RequestHeader("Authorization") String token) {
    return ResponseEntity.ok(workLogService.getMonthlyStats(extractId(token)));
  }

  @GetMapping("/today-target")
  public ResponseEntity<String> getTodayTarget(@RequestHeader("Authorization") String token) {
    return ResponseEntity.ok(workLogService.getTodayTarget(extractId(token)));
  }

  @PostMapping("/cancel")
  public ResponseEntity<Void> cancelWork(@RequestHeader("Authorization") String token) {
    workLogService.cancelWork(extractId(token));
    return ResponseEntity.ok().build();
  }
}
