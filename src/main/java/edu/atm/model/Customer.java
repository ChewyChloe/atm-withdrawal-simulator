package edu.atm.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "customers")
public class Customer {
    @Id
    private Long customerId;

    @Column(nullable = false, length = 64)
    private String customerName;

    @Column(nullable = false, unique = true, length = 32)
    private String idNumber;

    /** 使用者身份／對應資格：STANDARD, STUDENT, VIP, RESTRICTED */
    @Column(nullable = false, length = 32)
    private String identityType = "STANDARD";

    public Customer() {}

    public Customer(Long customerId, String customerName, String idNumber) {
        this(customerId, customerName, idNumber, "STANDARD");
    }

    public Customer(Long customerId, String customerName, String idNumber, String identityType) {
        this.customerId = customerId;
        this.customerName = customerName;
        this.idNumber = idNumber;
        this.identityType = identityType;
    }

    public String getCustomerInfo() {
        return String.format("Customer[id=%d, name=%s, idNumber=%s, identity=%s]",
                customerId, customerName, idNumber, identityType);
    }

    public Long getCustomerId() { return customerId; }
    public void setCustomerId(Long customerId) { this.customerId = customerId; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getIdNumber() { return idNumber; }
    public void setIdNumber(String idNumber) { this.idNumber = idNumber; }

    public String getIdentityType() { return identityType; }
    public void setIdentityType(String identityType) { this.identityType = identityType; }
}