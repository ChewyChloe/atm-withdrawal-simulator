package edu.atm.prototype;

import edu.atm.repository.AtmDataStore;
import edu.atm.service.AtmSessionManager;
import edu.atm.service.AuthenticationService;
import edu.atm.service.BalanceService;
import edu.atm.service.WithdrawalService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Clock;
import java.util.Map;

/** 正式 Java 核心邏輯整合接點（保留原本 /api/mock 路徑以無痛對接現有前端） */
@RestController
@RequestMapping("/api/mock")
public class MockScreenController {
    private static final String SESSION_KEY = "atmSessionManager";

    private final AtmDataStore dataStore;
    private final AuthenticationService authenticationService;
    private final BalanceService balanceService;
    private final WithdrawalService withdrawalService;

    public MockScreenController(
            AtmDataStore dataStore,
            AuthenticationService authenticationService,
            BalanceService balanceService,
            WithdrawalService withdrawalService) {
        this.dataStore = dataStore;
        this.authenticationService = authenticationService;
        this.balanceService = balanceService;
        this.withdrawalService = withdrawalService;
    }

    private AtmSessionManager sessionManager(HttpSession session) {
        synchronized (session) {
            var manager = (AtmSessionManager) session.getAttribute(SESSION_KEY);
            if (manager == null) {
                manager = new AtmSessionManager(
                        Clock.systemDefaultZone(),
                        dataStore,
                        authenticationService,
                        balanceService,
                        withdrawalService
                );
                session.setAttribute(SESSION_KEY, manager);
            }
            return manager;
        }
    }

    public record Action(String action, Long amount, String cardId, String pinInput) {}
    public record Preview(String screen, String scenario) {}

    private ResponseEntity<MockScreenSession.View> response(MockScreenSession.View view) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(view);
    }

    @GetMapping("/screen")
    public ResponseEntity<MockScreenSession.View> screen(HttpSession session) {
        return response(sessionManager(session).view());
    }

    @PostMapping("/action")
    public ResponseEntity<MockScreenSession.View> action(@RequestBody Action input, HttpSession session) {
        if (input.action() == null) throw new IllegalArgumentException();
        return response(sessionManager(session).action(input.action(), input.amount(), input.cardId(), input.pinInput()));
    }

    @PostMapping("/preview")
    public ResponseEntity<MockScreenSession.View> preview(@RequestBody Preview input, HttpSession session) {
        return response(sessionManager(session).preview(input.screen(), input.scenario()));
    }

    /** 方便展示／測試時一鍵重置帳戶餘額、鎖卡狀態與鈔票庫存 */
    @PostMapping("/reset")
    public ResponseEntity<Map<String, String>> reset(HttpSession session) {
        dataStore.resetToSeedData();
        session.removeAttribute(SESSION_KEY);
        return ResponseEntity.ok(Map.of("message", "ATM 測試資料已重置為初始狀態。"));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalid(IllegalArgumentException ex) {
        String msg = (ex.getMessage() != null && !ex.getMessage().isBlank())
                ? ex.getMessage()
                : "輸入無效，請檢查正整數金額或操作狀態。";
        return Map.of("message", msg);
    }
}