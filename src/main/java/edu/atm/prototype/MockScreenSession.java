package edu.atm.prototype;

import java.time.Clock;
import java.util.List;

/** 暫用展示狀態容器，非正式領域模型；收到 UML 後替換。無驗證、帳務或設備操作。 */
public final class MockScreenSession {
    public static final List<String> SCREENS = List.of("standby", "insert", "pin", "pinError", "locked", "insufficient", "services", "receiptPrompt", "printingReceipt", "receipt", "menu", "quick", "amount", "confirm", "processing", "cash", "card", "complete", "failure", "cancelled", "timeout");
    private final Clock clock;
    private String screen = "standby";
    private String scenario = "normal";
    private Long amount;
    private long deadline;
    private boolean exchangeThousand;
    private boolean reveal;
    private int pinFailures;
    private String cardId;
    private java.time.Instant transactionTime;

    public MockScreenSession(Clock clock) { this.clock = clock; }

    public record Banknote(int denomination, long count) {}

    public record View(String screen, Long amount, Long balance, int remainingSeconds,
                       String scenario, long[] quickAmounts, boolean mock, String cardId, List<Banknote> cashBundle, java.time.Instant transactionTime, boolean canExchangeThousand) {}

    public synchronized View view() {
        long now = clock.millis();
        if (screen.equals("processing") && now >= deadline) {
            if (scenario.equals("timeout")) open("timeout");
            else if (scenario.equals("normal") && !planCashBundle().isEmpty()) open("cash");
            else open("failure");
        }
        if (screen.equals("card") && now >= deadline) open("timeout");
        else if (now >= deadline) {
            if (List.of("cancelled", "failure", "locked").contains(screen)) open(cardId == null ? "standby" : "card");
            else if (List.of("complete", "timeout").contains(screen)) open("standby");
        }
        int remaining = screen.equals("card") ? (int)Math.max(0, (deadline - now + 999) / 1000) : 0;
        return new View(screen, amount, reveal && screen.equals("menu") ? MockSettings.BALANCE : null,
                remaining, scenario, MockSettings.QUICK_AMOUNTS.clone(), true, cardId, screen.equals("cash") ? planCashBundle() : List.of(), transactionTime, screen.equals("confirm") && canExchangeThousand());
    }

    private boolean canExchangeThousand() {
        return amount != null && amount >= 1000 && amount % 100 == 0;
    }

    private List<Banknote> planCashBundle() {
        if (amount == null || amount % 100 != 0) return List.of();
        var notes = new java.util.ArrayList<Banknote>();
        long thousands = amount / 1000 - (exchangeThousand ? 1 : 0);
        long hundreds = amount % 1000 / 100 + (exchangeThousand ? 10 : 0);
        if (thousands > 0) notes.add(new Banknote(1000, thousands));
        if (hundreds > 0) notes.add(new Banknote(100, hundreds));
        return List.copyOf(notes);
    }

    private void open(String next) {
        screen = next;
        if (next.equals("cash")) transactionTime = clock.instant();
        if (next.equals("standby")) transactionTime = null;
        reveal = false;
        deadline = clock.millis() + (next.equals("card") ? MockSettings.CARD_SECONDS * 1000L : next.equals("processing") ? MockSettings.PROCESS_MILLIS : MockSettings.DEVICE_MILLIS);
        if (next.equals("standby")) { pinFailures = 0; scenario = "normal"; cardId = null; }
        if (List.of("standby", "complete", "cancelled", "timeout", "failure", "card").contains(next)) amount = null;
    }

    public synchronized View action(String action, Long value) {
        return action(action, value, null, null);
    }

    public synchronized View action(String action, Long value, String selectedCard, String pinInput) {
        view();
        switch (action) {
            case "start" -> { if (screen.equals("standby")) open("insert"); }
            case "insert" -> {
                if (screen.equals("insert")) {
                    if (!"soil".equals(selectedCard) && !"ridge".equals(selectedCard)) throw new IllegalArgumentException();
                    cardId = selectedCard;
                    open("pin");
                }
            }
            case "submitPin" -> {
                if (screen.equals("pin")) {
                    if (pinInput == null || !pinInput.matches("[0-9]{1,12}")) throw new IllegalArgumentException();
                    if ("1234".equals(pinInput)) { pinFailures = 0; open("menu"); }
                    else open(++pinFailures >= MockSettings.PIN_ATTEMPTS ? "locked" : "pinError");
                }
            }
            case "retryPin" -> { if (screen.equals("pinError")) open("pin"); }
            case "retryAmount" -> { if (screen.equals("insufficient")) { amount = null; open("amount"); } }
            case "printReceipt" -> { if (screen.equals("receiptPrompt")) open("printingReceipt"); }
            case "receipt" -> { if (screen.equals("receiptPrompt")) open("receipt"); }
            case "services" -> { if (List.of("receipt", "receiptPrompt").contains(screen)) open("services"); }
            case "more" -> { if (screen.equals("services")) { amount = null; open("menu"); } }
            case "done" -> { if (screen.equals("services")) open("card"); }
            case "withdraw" -> { if (screen.equals("menu")) open("quick"); }
            case "custom" -> { if (screen.equals("menu") || screen.equals("quick")) open("amount"); }
            case "select" -> {
                if (List.of("menu", "quick", "amount").contains(screen)) {
                    if (value == null || value <= 0) throw new IllegalArgumentException("請輸入正整數展示金額");
                    amount = value; open(value > MockSettings.BALANCE ? "insufficient" : "confirm");
                }
            }
            case "submit", "submitSmallNotes" -> {
                if (screen.equals("confirm")) {
                    exchangeThousand = action.equals("submitSmallNotes") && canExchangeThousand();
                    open("processing");
                }
            } // 重複送出不重啟處理。
            case "takeCash" -> { if (screen.equals("cash")) open("receiptPrompt"); }
            case "takeReceipt" -> { if (screen.equals("printingReceipt")) open("services"); }
            case "takeCard" -> { if (screen.equals("card")) open("complete"); }
            case "cancel" -> { if (List.of("insert", "pin", "pinError", "insufficient", "menu", "quick", "amount", "confirm").contains(screen)) open("cancelled"); }
            case "returnCard" -> { if (List.of("cancelled", "timeout", "failure").contains(screen)) open("card"); }
            case "back" -> { if (List.of("quick", "amount", "confirm").contains(screen)) { amount = null; open("menu"); } }
            case "balance" -> { if (screen.equals("menu")) reveal = !reveal; }
            case "finish" -> { if (List.of("complete", "timeout").contains(screen)) { amount = null; scenario = "normal"; open("standby"); } }
            default -> throw new IllegalArgumentException("未知的展示操作");
        }
        return view();
    }

    public synchronized View preview(String target, String selectedScenario) {
        if (target == null || selectedScenario == null || !SCREENS.contains(target) || !List.of("normal", "dispenseFailure", "timeout").contains(selectedScenario))
            throw new IllegalArgumentException("未知的展示情境");
        scenario = selectedScenario;
        amount = List.of("confirm", "processing", "cash", "printingReceipt", "receipt", "receiptPrompt", "services").contains(target) ? 1000L : null;
        exchangeThousand = false;
        cardId = List.of("standby", "insert").contains(target) ? null : "soil";
        transactionTime = amount == null ? null : clock.instant();
        open(target);
        return view();
    }
}
