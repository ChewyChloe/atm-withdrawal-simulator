package edu.atm.prototype;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.Clock;
import java.util.Map;

/** 暫用 HTTP 畫面整合接點；第二階段以正式 Java 核心 adapter 取代。 */
@RestController
@RequestMapping("/api/mock")
public class MockScreenController {
    private MockScreenSession model(HttpSession session) {
        synchronized (session) {
            var model = (MockScreenSession) session.getAttribute("mockScreen");
            if (model == null) { model = new MockScreenSession(Clock.systemUTC()); session.setAttribute("mockScreen", model); }
            return model;
        }
    }
    public record Action(String action, Long amount, String cardId, String pinInput) {}
    public record Preview(String screen, String scenario) {}
    private ResponseEntity<MockScreenSession.View> response(MockScreenSession.View view) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(view);
    }
    @GetMapping("/screen") public ResponseEntity<MockScreenSession.View> screen(HttpSession session) { return response(model(session).view()); }
    @PostMapping("/action") public ResponseEntity<MockScreenSession.View> action(@RequestBody Action input, HttpSession session) {
        if (input.action() == null) throw new IllegalArgumentException();
        return response(model(session).action(input.action(), input.amount(), input.cardId(), input.pinInput()));
    }
    @PostMapping("/preview") public ResponseEntity<MockScreenSession.View> preview(@RequestBody Preview input, HttpSession session) {
        return response(model(session).preview(input.screen(), input.scenario()));
    }
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(org.springframework.http.HttpStatus.BAD_REQUEST)
    public Map<String,String> invalid() { return Map.of("message", "展示輸入無效，請檢查正整數金額或畫面名稱。"); }
}
