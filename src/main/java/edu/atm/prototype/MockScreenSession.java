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
    private boolean withdrawalReady;
    private boolean reveal;
    private int pinFailures;
    private String cardId;
    private String receiptCardId;
    private ReceiptChoice receiptChoice = ReceiptChoice.NONE;
    private String transactionReference;

    private enum ReceiptChoice { NONE, SCREEN, PRINT }
    private java.time.Instant transactionTime;

    public MockScreenSession(Clock clock) { this.clock = clock; }

    public record Banknote(int denomination, long count) {}

    public record ReceiptDetails(String terminalId, String location, String operatorBankCode,
                                 String issuerBankCode, String maskedAccount, String transactionType,
                                 String reference, String result, Long availableBalance) {}

    public record View(String screen, Long amount, Long balance, int remainingSeconds,
                       String scenario, long[] quickAmounts, boolean mock, String cardId, List<Banknote> cashBundle, java.time.Instant transactionTime, boolean canExchangeThousand, Long fee, boolean withdrawalReady, ReceiptDetails receiptDetails) {}

    public synchronized View view() {
        long now = clock.millis();
        if (screen.equals("processing") && now >= deadline) {
            if (scenario.equals("timeout")) open("timeout");
            else if (scenario.equals("normal") && !planCashBundle().isEmpty()) {
                withdrawalReady = true;
                receiptCardId = cardId;
                open("receiptPrompt");
            }
            else open("failure");
        }
        if (screen.equals("card") && now >= deadline) open("timeout");
        else if (now >= deadline) {
            if (List.of("cancelled", "failure", "locked").contains(screen)) open(cardId == null ? "standby" : "card");
            else if (List.of("complete", "timeout").contains(screen)) open("standby");
        }
        int remaining = screen.equals("card") ? (int)Math.max(0, (deadline - now + 999) / 1000) : 0;
        return new View(screen, amount, reveal && screen.equals("menu") ? MockSettings.BALANCE : null,
                remaining, scenario, MockSettings.QUICK_AMOUNTS.clone(), true, cardId, screen.equals("cash") ? planCashBundle() : List.of(), transactionTime, screen.equals("confirm") && canExchangeThousand(), receiptFee(), withdrawalReady, receiptDetails());
    }

    private Long receiptFee() {
        if (!screen.equals("receipt") && !screen.equals("printingReceipt")) return null;
        if ("soil".equals(receiptCardId)) return MockSettings.OWN_CARD_FEE;
        if ("ridge".equals(receiptCardId)) return MockSettings.OTHER_CARD_FEE;
        return null;
    }

    private ReceiptDetails receiptDetails() {
        if (!List.of("receipt", "printingReceipt").contains(screen) || receiptCardId == null) return null;
        boolean ownCard = "soil".equals(receiptCardId);
        return new ReceiptDetails(
                "ATM-DEMO-01", "吃土銀行展示點", "DEMO-01", ownCard ? "DEMO-01" : "DEMO-02",
                ownCard ? "0000****2026" : "0000****2027", ownCard ? "提款" : "跨行提款",
                transactionReference, "交易成功（展示）", null
        );
    }

    private void recordCashCollection() {
        transactionTime = clock.instant();
        transactionReference = java.util.UUID.randomUUID().toString();
        open(switch (receiptChoice) {
            case PRINT -> "printingReceipt";
            case SCREEN -> "receipt";
            case NONE -> "services";
        });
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

    private void clearWithdrawal() {
        withdrawalReady = false;
        amount = null;
        exchangeThousand = false;
        transactionTime = null;
        transactionReference = null;
        receiptCardId = null;
        receiptChoice = ReceiptChoice.NONE;
    }

    private void open(String next) {
        screen = next;
        if (List.of("services", "standby", "complete", "cancelled", "timeout", "failure").contains(next)) {
            clearWithdrawal();
        }
        reveal = false;
        deadline = clock.millis() + (next.equals("card") ? MockSettings.CARD_SECONDS * 1000L : next.equals("processing") ? MockSettings.PROCESS_MILLIS : MockSettings.DEVICE_MILLIS);
        if (next.equals("standby")) { pinFailures = 0; scenario = "normal"; cardId = null; }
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
            case "printReceipt", "receipt" -> {
                if (screen.equals("receiptPrompt")) {
                    receiptChoice = action.equals("printReceipt") ? ReceiptChoice.PRINT : ReceiptChoice.SCREEN;
                    open("cash");
                }
            }
            case "services" -> {
                if (screen.equals("receiptPrompt")) open("cash");
                else if (screen.equals("receipt")) open("services");
            }
            case "more" -> { if (screen.equals("services")) open("menu"); }
            case "done" -> { if (screen.equals("services")) open("card"); }
            case "withdraw" -> { if (screen.equals("menu") && !withdrawalReady) open("quick"); }
            case "custom" -> { if (!withdrawalReady && (screen.equals("menu") || screen.equals("quick"))) open("amount"); }
            case "select" -> {
                if (!withdrawalReady && List.of("menu", "quick", "amount").contains(screen)) {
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
            case "takeCash" -> { if (screen.equals("cash")) recordCashCollection(); }
            case "takeReceipt" -> { if (screen.equals("printingReceipt")) open("services"); }
            case "takeCard" -> {
                if (screen.equals("card")) {
                    cardId = null;
                    open("complete");
                }
            }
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
        withdrawalReady = List.of("receiptPrompt", "receipt", "printingReceipt", "cash").contains(target);
        cardId = List.of("standby", "insert").contains(target) ? null : "soil";
        receiptCardId = cardId;
        receiptChoice = ReceiptChoice.NONE;
        boolean showsReceipt = List.of("receipt", "printingReceipt").contains(target);
        transactionTime = showsReceipt ? clock.instant() : null;
        transactionReference = showsReceipt ? java.util.UUID.randomUUID().toString() : null;
        open(target);
        return view();
    }
}
