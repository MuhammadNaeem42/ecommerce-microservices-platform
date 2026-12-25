package com.ujjaval.ecommerce.selleraccountservice.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class NotificationRequest {

    @Min(0)
    @Max(2)
    private int severityLevel;

    @NotBlank
    @Size(max = 1000)
    private String notificationMsg;
}
