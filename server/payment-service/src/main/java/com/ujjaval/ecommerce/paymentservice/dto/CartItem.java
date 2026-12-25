package com.ujjaval.ecommerce.paymentservice.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CartItem {

    @NotNull
    @Min(1)
    private Integer productId;

    @NotNull
    @Min(1)
    @Max(10)
    private Integer quantity;
}
