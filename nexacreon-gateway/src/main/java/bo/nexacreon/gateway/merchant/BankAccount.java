package bo.nexacreon.gateway.merchant;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** Cuenta bancaria del comercio, a donde se le transfieren las liquidaciones. */
@Embeddable
public class BankAccount {

    @Column(name = "bank_name", length = 60)
    private String bankName;

    @Enumerated(EnumType.STRING)
    @Column(name = "bank_account_type", length = 20)
    private BankAccountType accountType;

    @Column(name = "bank_account_number", length = 20)
    private String accountNumber;

    @Column(name = "bank_account_holder", length = 120)
    private String holderName;

    @Column(name = "bank_holder_document", length = 20)
    private String holderDocument;

    @Column(name = "bank_account_currency", length = 3)
    private String currency;

    protected BankAccount() {
    }

    public BankAccount(String bankName, BankAccountType accountType, String accountNumber, String holderName,
                       String holderDocument, String currency) {
        this.bankName = bankName;
        this.accountType = accountType;
        this.accountNumber = accountNumber;
        this.holderName = holderName;
        this.holderDocument = holderDocument;
        this.currency = currency;
    }

    public boolean isComplete() {
        return bankName != null && accountType != null && accountNumber != null && holderName != null
                && holderDocument != null && currency != null;
    }

    public String getBankName() { return bankName; }
    public BankAccountType getAccountType() { return accountType; }
    public String getAccountNumber() { return accountNumber; }
    public String getHolderName() { return holderName; }
    public String getHolderDocument() { return holderDocument; }
    public String getCurrency() { return currency; }
}
