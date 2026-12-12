package hibernate.entitymanager.locking.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "locked_accounts")
@Data
@NoArgsConstructor
public class Account {

    @Id
    @GeneratedValue
    private Long id;

    @Column(name = "account_type", nullable = false)
    private String type;

    @Column(nullable = false)
    private double balance;

    /**
     * Optimistic locking is based on this column.
     * Hibernate reads the version while loading the entity and adds it to the WHERE clause of every UPDATE:
     * <p>
     * UPDATE locked_accounts SET balance = ?, version = ? WHERE id = ? AND version = ?
     * <p>
     * If the row was changed by somebody else in the meantime, no rows are updated and Hibernate throws
     * an OptimisticLockException.
     */
    @Version
    @Column(name = "version")
    private Long version;

    public Account(String type, double balance) {
        this.type = type;
        this.balance = balance;
    }
}
