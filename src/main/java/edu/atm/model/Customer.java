package edu.atm.model;

public class Customer {
    private Long customerId;
    private String customerName;
    private String idNumber;

    public Customer() {}

    public Customer(Long customerId, String customerName, String idNumber) {
        this.customerId = customerId;
        this.customerName = customerName;
        this.idNumber = idNumber;
    }

    public String getCustomerInfo() {
        return String.format("Customer[id=%d, name=%s, idNumber=%s]", customerId, customerName, idNumber);
    }

    public Long getCustomerId() { return customerId; }
    public void setCustomerId(Long customerId) { this.customerId = customerId; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getIdNumber() { return idNumber; }
    public void setIdNumber(String idNumber) { this.idNumber = idNumber; }
}