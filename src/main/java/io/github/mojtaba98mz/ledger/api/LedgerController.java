package io.github.mojtaba98mz.ledger.api;

import java.util.List;

import io.github.mojtaba98mz.ledger.account.AccountRepository;
import io.github.mojtaba98mz.ledger.trade.DepositCommand;
import io.github.mojtaba98mz.ledger.trade.IdempotencyKeyReuseException;
import io.github.mojtaba98mz.ledger.trade.InsufficientBalanceException;
import io.github.mojtaba98mz.ledger.trade.LedgerResult;
import io.github.mojtaba98mz.ledger.trade.TradeCommand;
import io.github.mojtaba98mz.ledger.trade.TradingFacade;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customers/{customerId}")
public class LedgerController {

    private final TradingFacade trading;
    private final AccountRepository accounts;

    public LedgerController(TradingFacade trading, AccountRepository accounts) {
        this.trading = trading;
        this.accounts = accounts;
    }

    @PostMapping("/deposits")
    public ResponseEntity<LedgerResult> deposit(
            @PathVariable String customerId,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 255) String idempotencyKey,
            @Valid @RequestBody DepositRequest request) {
        return respond(trading.deposit(new DepositCommand(idempotencyKey, customerId, request.amountEur())));
    }

    @PostMapping("/trades")
    public ResponseEntity<LedgerResult> trade(
            @PathVariable String customerId,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 255) String idempotencyKey,
            @Valid @RequestBody TradeRequest request) {
        return respond(trading.trade(new TradeCommand(
                idempotencyKey, customerId, request.side(), request.grams(), request.pricePerGram())));
    }

    @GetMapping("/balances")
    public List<BalanceResponse> balances(@PathVariable String customerId) {
        return accounts.findByOwner(customerId).stream()
                .map(a -> new BalanceResponse(a.getAsset(), a.getBalance()))
                .toList();
    }

    private static ResponseEntity<LedgerResult> respond(LedgerResult result) {
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result);
    }

    @ExceptionHandler(InsufficientBalanceException.class)
    ProblemDetail insufficientBalance(InsufficientBalanceException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
    }

    @ExceptionHandler(IdempotencyKeyReuseException.class)
    ProblemDetail keyReuse(IdempotencyKeyReuseException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
    }
}
