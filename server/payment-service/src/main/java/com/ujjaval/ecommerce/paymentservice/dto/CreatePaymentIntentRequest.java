package com.ujjaval.ecommerce.paymentservice.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.util.List;

/**
 * What the browser sends to start a checkout. There is deliberately no amount here: the server looks up
 * every price in the catalog, so a tampered request cannot change what the customer is charged.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CreatePaymentIntentRequest {

    @NotEmpty
    @Size(max = 50)
    private List<@Valid @NotNull CartItem> items;

    @NotBlank
    private String shippingOption;

    @NotNull
    @Valid
    private ShippingAddress shippingAddress;
}
