package com.campuseats.web;

import static com.campuseats.web.PlatformViewFactory.project;

import com.campuseats.api.Commands;
import com.campuseats.web.PlatformViews.*;
import com.campuseats.business.AddressService;
import com.campuseats.platform.*;
import com.campuseats.security.Actor;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
    name = "campus.legacy-api",
    havingValue = "false",
    matchIfMissing = true)
@RequestMapping("/api/v1")
public class PlatformCheckoutController {
  public record CheckoutError(
      String code, String message, CheckoutService.CheckoutIssue data, String requestId) {}

  private final StoreCart cart;
  private final CheckoutService checkout;
  private final AddressService addresses;
  private final com.campuseats.payment.PaymentService payments;

  public PlatformCheckoutController(
      StoreCart cart,
      CheckoutService checkout,
      AddressService addresses,
      com.campuseats.payment.PaymentService payments) {
    this.cart = cart;
    this.checkout = checkout;
    this.addresses = addresses;
    this.payments = payments;
  }

  @PostMapping("/user/stores/{storeId}/cart/clear")
  public void clearCart(@PathVariable long storeId, @Valid @RequestBody Commands.Version input) {
    cart.clearCurrent(storeId, input.version());
  }

  @PostMapping("/user/orders/{id}/reorder")
  public ReorderResponse reorder(@PathVariable long id, @Valid @RequestBody Commands.Version input) {
    return project(ReorderResponse.class, cart.reorder(id, input.version()));
  }

  @GetMapping("/user/stores/{storeId}/cart")
  public CartResponse cart(@PathVariable long storeId) {
    return project(CartResponse.class, cart.view(storeId));
  }

  @GetMapping("/user/carts")
  public List<CartResponse> carts() {
    return cart.all().stream()
        .map(row -> project(CartResponse.class, row))
        .toList();
  }

  @PostMapping("/user/stores/{storeId}/cart/items")
  public CartResponse cartChange(
      @PathVariable long storeId, @Valid @RequestBody PlatformCommands.CartChange input) {
    return project(CartResponse.class, cart.change(storeId, input));
  }

  @GetMapping("/user/addresses")
  public List<AddressResponse> addresses() {
    return addresses.list(Actor.user().id()).stream()
        .map(row -> project(AddressResponse.class, row))
        .toList();
  }

  @PostMapping("/user/addresses")
  public AddressId address(@Valid @RequestBody Commands.Address input) {
    return new AddressId(Long.toString(addresses.save(Actor.user().id(), null, input)));
  }

  @PutMapping("/user/addresses/{id}")
  public AddressId addressUpdate(@PathVariable long id, @Valid @RequestBody Commands.Address input) {
    return new AddressId(Long.toString(addresses.save(Actor.user().id(), id, input)));
  }

  @DeleteMapping("/user/addresses/{id}")
  public void addressDelete(@PathVariable long id) {
    addresses.remove(Actor.user().id(), id);
  }

  @PostMapping("/user/addresses/{id}/default")
  public void addressDefault(@PathVariable long id) {
    addresses.makeDefault(Actor.user().id(), id);
  }

  @PostMapping("/user/checkouts/preview")
  @ApiResponse(responseCode = "200", useReturnTypeSchema = true, description = "OK")
  @ApiResponse(responseCode = "409", description = "结算条件变化",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = CheckoutError.class)))
  public CheckoutService.Quote preview(@Valid @RequestBody PlatformCommands.Checkout input) {
    return checkout.preview(input);
  }

  @PostMapping("/user/checkouts")
  @ApiResponse(responseCode = "200", useReturnTypeSchema = true, description = "OK")
  @ApiResponse(responseCode = "409", description = "结算条件变化",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = CheckoutError.class)))
  public CheckoutResponse submit(
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody PlatformCommands.Checkout input) {
    return project(CheckoutResponse.class, checkout.submit(key, input));
  }

  @GetMapping("/user/checkouts")
  public List<CheckoutResponse> checkouts(
      @RequestParam(required = false) Long beforeId,
      @RequestParam(required = false) Integer limit) {
    return checkout.list(beforeId, limit).stream()
        .map(row -> project(CheckoutResponse.class, row))
        .toList();
  }

  @GetMapping("/user/checkouts/by-request/{key}")
  public CheckoutResponse checkoutKey(@PathVariable String key) {
    return project(CheckoutResponse.class, checkout.byKey(key));
  }

  @GetMapping("/user/checkouts/{id}")
  public CheckoutResponse checkout(@PathVariable long id) {
    return project(CheckoutResponse.class, checkout.detail(id));
  }

  @PostMapping("/user/checkouts/{id}/pay")
  public CheckoutResponse pay(@PathVariable long id, @Valid @RequestBody Commands.Version input) {
    return project(CheckoutResponse.class, checkout.pay(id, input.version()));
  }

  @PostMapping("/user/checkouts/{id}/cancel")
  public CheckoutResponse checkoutCancel(@PathVariable long id, @Valid @RequestBody Commands.Version input) {
    return project(CheckoutResponse.class, payments.cancel(id, input.version()));
  }
}
