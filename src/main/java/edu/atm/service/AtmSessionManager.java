package edu.atm.service;

import edu.atm.model.Account;
import edu.atm.model.AtmCard;
import edu.atm.model.CashDispenser;
import edu.atm.model.TransactionRecord;
import edu.atm.prototype.MockScreenSession;
import edu.atm.repository.AtmDataStore;
import edu.atm.state.AtmState;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * 協調單次 ATM 操作的工作階段（對應 ATMUserInterface、State-Chart 與 Sequence Diagram）
 */
public class AtmSessionManager implements jakarta.servlet.http.HttpSessionBindingListener {
    private static final long[] QUICK_AMOUNTS = {1000L, 2000L, 3000L, 5000L, 10000L, 20000L};
    private static final int CARD_TIMEOUT_SECONDS = 36;
    private static final long PROCESS_MILLIS = 1200L;
    private static final long DEVICE_MILLIS = 1800L;

    private final Clock clock;
    private final AtmDataStore dataStore;
    private final AuthenticationService authenticationService;
    private final BalanceService balanceService;
    private final WithdrawalService withdrawalService;

    private AtmState state = AtmState.IDLE_WELCOME;
    private String screen = "standby";
    private String scenario = "normal";

    private AtmCard currentCard;
    private Account currentAccount;
    private String cardId;
    private String receiptCardId;

    private Long amount;
    private long deadline;
    private boolean exchangeThousand;
    private boolean withdrawalReady;
    private BalanceService.BalanceResult balanceInquiry;
    private boolean paperReady;

    private List<MockScreenSession.Banknote> dispensedNotes = List.of();
    private WithdrawalService.PreparedWithdrawal preparedWithdrawal;
    private TransactionRecord lastTransactionRecord;
    private Instant transactionTime;
    private String transactionReference;
    private Long lastBalanceAfterTx;
    private String lastMessage;

    public AtmSessionManager(
            Clock clock,
            AtmDataStore dataStore,
            AuthenticationService authenticationService,
            BalanceService balanceService,
            WithdrawalService withdrawalService) {
        this.clock = clock;
        this.dataStore = dataStore;
        this.authenticationService = authenticationService;
        this.balanceService = balanceService;
        this.withdrawalService = withdrawalService;
    }

    public synchronized AtmState getCurrentState() {
        return state;
    }

    public synchronized String getLastMessage() {
        return lastMessage;
    }

    public synchronized MockScreenSession.View view() {
        long now = clock.millis();

        if ("processing".equals(screen) && now >= deadline) {
            handleProcessingComplete();
        }

        if ("card".equals(screen) && now >= deadline) {
            // 未取卡不吐鈔，結束時退回尚未出鈔的扣款。
            open("cardTimeout", AtmState.SESSION_ENDED);
        } else if (now >= deadline) {
            if (List.of("cancelled", "failure", "locked").contains(screen)) {
                open(cardId == null ? "standby" : "card",
                        cardId == null ? AtmState.IDLE_WELCOME : AtmState.EJECTING_ERROR);
            } else if (List.of("complete", "timeout", "cardTimeout").contains(screen)) {
                open("standby", AtmState.IDLE_WELCOME);
            }
        }

        int remaining = "card".equals(screen)
                ? (int) Math.max(0, (deadline - now + 999) / 1000)
                : 0;

        return new MockScreenSession.View(
                screen,
                amount,
                null,
                remaining,
                scenario,
                QUICK_AMOUNTS.clone(),
                false, // 已切換為正式 Java 核心邏輯
                cardId,
                "cash".equals(screen) ? dispensedNotes : List.of(),
                transactionTime,
                "confirm".equals(screen) && canExchangeThousand(),
                receiptFee(),
                withdrawalReady,
                receiptDetails(),
                lastMessage,
                balanceInquiry != null,
                paperReady
        );
    }

    public synchronized MockScreenSession.View action(String action, Long value, String selectedCard, String pinInput) {
        view();
        switch (action) {
            case "start" -> {
                if ("standby".equals(screen)) {
                    open("insert", AtmState.WAITING_FOR_CARD);
                }
            }
            case "insert" -> handleInsert(selectedCard);
            case "submitPin" -> handleSubmitPin(pinInput);
            case "balance" -> {
                if ("menu".equals(screen) && currentAccount != null) {
                    balanceInquiry = balanceService.checkBalance(currentAccount, today());
                    receiptCardId = cardId;
                    transactionTime = clock.instant();
                    open("receipt", AtmState.CHECKING_BALANCE);
                }
            }
            case "withdraw" -> {
                if ("menu".equals(screen) && !withdrawalReady) {
                    open("quick", AtmState.SELECTING_OR_ENTERING_AMOUNT);
                }
            }
            case "custom" -> {
                if (!withdrawalReady && ("menu".equals(screen) || "quick".equals(screen))) {
                    open("amount", AtmState.SELECTING_OR_ENTERING_AMOUNT);
                }
            }
            case "select" -> handleSelectAmount(value);
            case "retryAmount" -> {
                if ("insufficient".equals(screen)) {
                    amount = null;
                    open("amount", AtmState.SELECTING_OR_ENTERING_AMOUNT);
                }
            }
            case "submit", "submitSmallNotes" -> {
                if ("confirm".equals(screen)) {
                    lastMessage = null;
                    exchangeThousand = "submitSmallNotes".equals(action) && canExchangeThousand();
                    open("processing", AtmState.VALIDATING_LIMIT_AND_BALANCE);
                }
            }
            case "takeCard" -> handleTakeCard();
            case "takeCash" -> {
                if ("cash".equals(screen)) {
                    open("receipt", AtmState.DISPENSING_AND_RECEIPT);
                }
            }
            case "printReceipt" -> {
                if ("receipt".equals(screen)) {
                    if (balanceInquiry == null) markReceiptPrinted();
                    open("printingReceipt", AtmState.DISPENSING_AND_RECEIPT);
                }
            }
            case "receiptDispensed" -> {
                if (balanceInquiry != null && "printingReceipt".equals(screen)) {
                    paperReady = true;
                    open("card", AtmState.EJECTING_CARD);
                }
            }
            case "takeReceipt" -> {
                if (paperReady) {
                    paperReady = false;
                    if ("complete".equals(screen)) clearWithdrawal();
                } else if (balanceInquiry == null && "printingReceipt".equals(screen)) {
                    open("complete", AtmState.SESSION_ENDED);
                }
            }
            case "skipPrint" -> {
                if ("receipt".equals(screen)) {
                    if (balanceInquiry != null) open("card", AtmState.EJECTING_CARD);
                    else open("complete", AtmState.SESSION_ENDED);
                }
            }
            case "more", "done" -> { }
            case "cancel" -> {
                if (List.of("insert", "pin", "insufficient", "menu", "quick", "amount", "confirm").contains(screen)) {
                    open("cancelled", AtmState.EJECTING_ERROR);
                }
            }
            case "returnCard" -> {
                if (List.of("cancelled", "timeout", "cardTimeout", "failure").contains(screen)) {
                    open("card", AtmState.EJECTING_CARD);
                }
            }
            case "back" -> {
                if (List.of("quick", "amount", "confirm").contains(screen)) {
                    amount = null;
                    open("menu", AtmState.SELECTING_SERVICE);
                }
            }
            case "finish" -> {
                if (List.of("complete", "timeout", "cardTimeout").contains(screen)) {
                    open("standby", AtmState.IDLE_WELCOME);
                }
            }
            default -> throw new IllegalArgumentException("未知的 ATM 操作: " + action);
        }
        return view();
    }

    /** 保留給開發預覽頁（dev.html）使用 */
    public synchronized MockScreenSession.View preview(String target, String selectedScenario) {
        if (target == null || selectedScenario == null
                || !MockScreenSession.SCREENS.contains(target)
                || !List.of("normal", "dispenseFailure", "timeout").contains(selectedScenario)) {
            throw new IllegalArgumentException("未知的展示情境");
        }
        clearWithdrawal();
        lastMessage = null;
        scenario = selectedScenario;
        amount = List.of("confirm", "processing", "cash", "printingReceipt", "receipt").contains(target)
                ? 1000L : null;
        exchangeThousand = false;
        withdrawalReady = List.of("receipt", "printingReceipt", "cash").contains(target);
        cardId = List.of("standby", "insert").contains(target) ? null : "soil";
        currentCard = cardId == null ? null : dataStore.findCardById(cardId).orElse(null);
        currentAccount = currentCard == null ? null : dataStore.findAccountByNumber(currentCard.getAccountNumber()).orElse(null);
        receiptCardId = cardId;
        dispensedNotes = "cash".equals(target) ? List.of(new MockScreenSession.Banknote(1000, 1)) : List.of();
        boolean showsReceipt = List.of("receipt", "printingReceipt").contains(target);
        transactionTime = showsReceipt ? clock.instant() : null;
        transactionReference = showsReceipt ? UUID.randomUUID().toString() : null;
        lastBalanceAfterTx = currentAccount != null ? currentAccount.getBalance() : null;
        open(target, mapScreenToState(target));
        return view();
    }

    private void handleInsert(String selectedCard) {
        if (!"insert".equals(screen)) return;
        AtmCard found = dataStore.findCardById(selectedCard)
                .orElseThrow(() -> new IllegalArgumentException("無效的卡片 ID: " + selectedCard));
        this.lastMessage = null;
        this.currentCard = found;
        this.cardId = found.getCardId();

        if (found.isLocked()) {
            this.lastMessage = "卡片已鎖定，請洽發卡銀行。";
            open("locked", AtmState.EJECTING_ERROR);
            return;
        }
        open("pin", AtmState.AUTHENTICATING_PIN);
    }

    private void handleSubmitPin(String pinInput) {
        if (!"pin".equals(screen)) return;
        if (pinInput == null || !pinInput.matches("[0-9]{1,12}")) {
            throw new IllegalArgumentException("PIN 必須為 1 至 12 位數字。");
        }
        AuthenticationService.AuthResult result = authenticationService.verifyPassword(cardId, pinInput);
        this.lastMessage = result.message();

        switch (result.status()) {
            case SUCCESS -> {
                this.currentCard = result.card();
                this.currentAccount = result.account();
                open("menu", AtmState.SELECTING_SERVICE);
            }
            case INVALID_PIN -> open("card", AtmState.EJECTING_ERROR);
            case CARD_LOCKED, CARD_NOT_FOUND -> open("locked", AtmState.EJECTING_ERROR);
        }
    }

    private void handleSelectAmount(Long value) {
        if (withdrawalReady || !List.of("menu", "quick", "amount").contains(screen)) return;
        if (value == null || value <= 0) {
            throw new IllegalArgumentException("請輸入正整數金額。");
        }
        this.amount = value;

        WithdrawalService.ValidationResult check =
                withdrawalService.validateWithdrawal(currentAccount, value, false, today());
        this.lastMessage = check.message();

        if (check.isValid()) {
            open("confirm", AtmState.CONFIRMING_WITHDRAWAL);
        } else if (check.status() == WithdrawalService.ValidationStatus.ABNORMAL_ACCOUNT) {
            // UC-01 8a3：帳戶異常直接終止交易並退卡
            open("failure", AtmState.EJECTING_ERROR);
        } else {
            // UC-01 8a1 / 8a2 / 8a4：餘額不足、超過限額、金額非百元倍數或機台現鈔不足 -> 允許重輸金額
            open("insufficient", AtmState.SELECTING_OR_ENTERING_AMOUNT);
        }
    }

    private void handleProcessingComplete() {
        if ("timeout".equals(scenario)) {
            open("timeout", AtmState.SESSION_ENDED);
            return;
        }
        if ("dispenseFailure".equals(scenario)) {
            open("failure", AtmState.EJECTING_ERROR);
            return;
        }

        var prepared = withdrawalService.prepareWithdrawal(currentCard, currentAccount, amount, exchangeThousand, today());
        if (prepared.record() == null) {
            lastMessage = prepared.validation().message();
            open("failure", AtmState.EJECTING_ERROR);
            return;
        }
        preparedWithdrawal = prepared;
        lastTransactionRecord = prepared.record();
        transactionTime = prepared.record().getTransactionTime().atZone(clock.getZone()).toInstant();
        transactionReference = prepared.record().getReference();
        lastMessage = null;
        exchangeThousand = prepared.validation().effectiveExchangeHundredBills();
        withdrawalReady = true;
        receiptCardId = cardId;
        open("card", AtmState.EJECTING_CARD);
    }

    private void handleTakeCard() {
        if (!"card".equals(screen)) return;
        if (currentCard != null) currentCard.ejectCard();
        cardId = null;

        if (preparedWithdrawal == null) {
            open("complete", AtmState.SESSION_ENDED);
            return;
        }

        state = AtmState.PROCESSING_TRANSACTION;
        var outcome = withdrawalService.dispensePrepared(preparedWithdrawal);
        preparedWithdrawal = null;
        if (!outcome.success()) {
            lastMessage = outcome.message();
            open("failure", AtmState.EJECTING_ERROR);
            return;
        }
        lastMessage = null;
        dispensedNotes = outcome.dispensedNotes().stream()
                .map(note -> new MockScreenSession.Banknote(note.denomination(), note.count()))
                .toList();
        lastTransactionRecord = outcome.record();
        lastBalanceAfterTx = outcome.remainingBalance();
        open("cash", AtmState.DISPENSING_AND_RECEIPT);
    }

    private void markReceiptPrinted() {
        if (lastTransactionRecord != null && currentAccount != null) {
            withdrawalService.printReceipt(lastTransactionRecord, currentAccount);
        }
    }

    private boolean canExchangeThousand() {
        if (amount == null || amount < 1000 || amount % 100 != 0) {
            return false;
        }
        return dataStore.getCashDispenser().canDispense(amount, true);
    }

    private Long receiptFee() {
        if (balanceInquiry != null || (!"receipt".equals(screen) && !"printingReceipt".equals(screen))) return null;
        if (lastTransactionRecord != null) return lastTransactionRecord.getFee();
        return currentAccount != null ? withdrawalService.calculateFee(currentAccount) : 0L;
    }

    private MockScreenSession.ReceiptDetails receiptDetails() {
        if ((!paperReady && !List.of("receipt", "printingReceipt").contains(screen)) || receiptCardId == null) {
            return null;
        }
        String issuerCode = currentAccount != null ? currentAccount.getBankCode() : "DEMO-01";
        boolean ownCard = WithdrawalService.OPERATOR_BANK_CODE.equalsIgnoreCase(issuerCode);
        String maskedAcc = currentAccount != null ? currentAccount.getMaskedAccountNumber() : "0000****0000";
        return new MockScreenSession.ReceiptDetails(
                WithdrawalService.ATM_ID,
                "吃土銀行展示點",
                WithdrawalService.OPERATOR_BANK_CODE,
                issuerCode,
                balanceInquiry != null ? balanceInquiry.maskedAccount() : maskedAcc,
                balanceInquiry != null ? "餘額查詢" : ownCard ? "提款" : "跨行提款",
                transactionReference,
                "交易成功",
                balanceInquiry != null ? balanceInquiry.balance() : lastBalanceAfterTx
        );
    }

    @Override
    public synchronized void valueUnbound(jakarta.servlet.http.HttpSessionBindingEvent event) {
        clearWithdrawal();
    }

    private void clearWithdrawal() {
        withdrawalService.cancelBeforeDispense(preparedWithdrawal);
        preparedWithdrawal = null;
        balanceInquiry = null;
        paperReady = false;
        withdrawalReady = false;
        amount = null;
        exchangeThousand = false;
        dispensedNotes = List.of();
        lastTransactionRecord = null;
        transactionTime = null;
        transactionReference = null;
        receiptCardId = null;
        lastBalanceAfterTx = null;
    }

    private void open(String nextScreen, AtmState nextState) {
        this.screen = nextScreen;
        this.state = nextState;
        if (List.of("standby", "cancelled", "timeout", "cardTimeout", "failure").contains(nextScreen)
                || ("complete".equals(nextScreen) && !paperReady)) {
            clearWithdrawal();
        }
        long duration = switch (nextScreen) {
            case "card" -> CARD_TIMEOUT_SECONDS * 1000L;
            case "processing" -> PROCESS_MILLIS;
            default -> DEVICE_MILLIS;
        };
        this.deadline = clock.millis() + duration;

        if ("standby".equals(nextScreen)) {
            this.scenario = "normal";
            this.cardId = null;
            this.currentCard = null;
            this.currentAccount = null;
            this.lastMessage = null;
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private AtmState mapScreenToState(String target) {
        return switch (target) {
            case "standby" -> AtmState.IDLE_WELCOME;
            case "insert" -> AtmState.WAITING_FOR_CARD;
            case "pin" -> AtmState.AUTHENTICATING_PIN;
            case "locked", "cancelled", "failure" -> AtmState.EJECTING_ERROR;
            case "menu" -> AtmState.SELECTING_SERVICE;
            case "quick", "amount", "insufficient" -> AtmState.SELECTING_OR_ENTERING_AMOUNT;
            case "confirm" -> AtmState.CONFIRMING_WITHDRAWAL;
            case "processing" -> AtmState.PROCESSING_TRANSACTION;
            case "card" -> AtmState.EJECTING_CARD;
            case "cash", "printingReceipt", "receipt" -> AtmState.DISPENSING_AND_RECEIPT;
            default -> AtmState.SESSION_ENDED;
        };
    }
}