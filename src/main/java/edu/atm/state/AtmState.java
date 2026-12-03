package edu.atm.state;

/**
 * 對應 UML State-Chart Diagram 的系統狀態機
 */
public enum AtmState {
    IDLE_WELCOME,                 // IdleWelcome：待機歡迎畫面
    WAITING_FOR_CARD,             // WaitingForCard：等待插卡
    AUTHENTICATING_PIN,           // AuthenticatingPIN：驗證 PIN 碼
    EJECTING_ERROR,               // EjectingError：驗證失敗／鎖卡／異常退卡中
    SELECTING_SERVICE,            // 主選單（提款 / 查詢餘額，對應 Activity 與 Check Balance）
    CHECKING_BALANCE,             // 顯示餘額與選擇是否列印餘額收據
    SELECTING_OR_ENTERING_AMOUNT, // SelectingOrEnteringAmount：選擇快速金額或自行輸入金額
    CONFIRMING_WITHDRAWAL,        // 確認金額與是否換百鈔 (UC-01 S-2)
    VALIDATING_LIMIT_AND_BALANCE, // ValidatingLimitAndBalance：檢核帳戶狀態、每日限額、餘額、機台現鈔
    PROCESSING_TRANSACTION,       // ProcessingTransaction：扣款與寫入交易紀錄
    EJECTING_CARD,                // EjectingCard：先退卡並等待取卡 (BR-03 強制順序)
    DISPENSING_AND_RECEIPT,       // DispensingAndReceipt：吐鈔與選擇列印收據
    SESSION_ENDED                 // SessionEnded：交易結束，準備回到待機
}