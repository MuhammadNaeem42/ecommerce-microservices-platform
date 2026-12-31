package com.dosh.ecommerce.notificationservice.mail;

import com.dosh.ecommerce.notificationservice.dto.NotificationDtos.*;
import com.dosh.ecommerce.notificationservice.entity.RenderedEmail;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Locale;

/**
 * The emails customers get, as plain text and as simple HTML (inline styles, as mail apps ignore style sheets).
 * Every value from an order is escaped before it goes into the HTML.
 */
@Component
public class EmailTemplates {

    private static final String INK = "#1B2A41";
    private static final String MUTED = "#5B6B7F";
    private static final String LINE = "#D9E0E8";
    private static final String STITCH = "#E3A82B";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US);

    private final String storeName;
    private final String publicUrl;
    private final String defaultCurrency;
    private final ZoneId zone;

    public EmailTemplates(@Value("${notifications.store-name:Storefront}") String storeName,
                          @Value("${notifications.public-url:http://localhost:3000}") String publicUrl,
                          @Value("${notifications.store-currency:usd}") String defaultCurrency,
                          @Value("${notifications.time-zone:UTC}") String timeZone) {
        this.storeName = storeName.isBlank() ? "Storefront" : storeName.trim();
        this.publicUrl = publicUrl.replaceAll("/+$", "");
        this.defaultCurrency = defaultCurrency;
        this.zone = ZoneId.of(timeZone == null || timeZone.isBlank() ? "UTC" : timeZone.trim());
    }

    public String storeName() {
        return storeName;
    }

    // ---- orders ----

    public RenderedEmail order(OrderEvent event, OrderDetails o) {
        String currency = o.currency() == null || o.currency().isBlank() ? defaultCurrency : o.currency();
        boolean cash = "CASH_ON_DELIVERY".equals(o.paymentMethod());
        String hi = "Hi " + (o.firstName() == null || o.firstName().isBlank() ? "there" : o.firstName().trim()) + ",";
        // guests have no My orders: they follow the order with its number and their email
        String link = o.signedIn() ? publicUrl + "/orders/" + o.orderId() : publicUrl + "/track-order?order=" + o.orderId();
        String linkLabel = o.signedIn() ? "See your order" : "Track your order";

        String subject;
        List<String> intro = new ArrayList<>();
        switch (event) {
            case PLACED -> {
                subject = "Your order #" + o.orderId() + " is confirmed";
                intro.add("Thanks for your order. We'll email you again when it ships.");
                intro.add(cash ? "You pay " + money(o.total(), currency) + " in cash when it arrives."
                        : "We've received your card payment of " + money(o.total(), currency) + ".");
            }
            case SHIPPED -> {
                subject = "Your order #" + o.orderId() + " is on its way";
                intro.add("Good news: your order has left us.");
                if (o.trackingNumber() != null && !o.trackingNumber().isBlank()) {
                    intro.add("Tracking number: " + (o.carrier() == null || o.carrier().isBlank() ? "" : o.carrier().trim() + " ")
                            + o.trackingNumber().trim());
                }
                if (cash) {
                    intro.add("Please have " + money(o.total(), currency) + " ready in cash for the courier.");
                }
            }
            case DELIVERED -> {
                subject = "Your order #" + o.orderId() + " has arrived";
                intro.add("Your order has been delivered. We hope you love it.");
                if (o.returnBy() != null) {
                    intro.add("Not quite right? You can ask to return items from your order page until "
                            + DATE.format(o.returnBy().atZone(zone)) + ".");
                }
                if (o.signedIn()) {
                    intro.add("Once you've tried it, a review on the product's page helps other shoppers choose.");
                }
            }
            case CANCELLED -> {
                subject = "Your order #" + o.orderId() + " was cancelled";
                intro.add("Your order has been cancelled.");
                if (o.cancelReason() != null && !o.cancelReason().isBlank()) {
                    intro.add("Reason: " + o.cancelReason().trim());
                }
                if (positive(o.refunded())) {
                    intro.add("We've refunded " + money(o.refunded(), currency)
                            + " to your card. Refunds usually show up within 5 to 10 business days.");
                } else if (cash) {
                    intro.add("You don't need to pay anything.");
                }
            }
            case PACKAGE_SHIPPED -> {
                PackageInfo k = o.pkg();
                subject = "Part of your order #" + o.orderId() + " is on its way";
                intro.add("Package " + k.number() + " of " + k.count() + ", from " + sender(k) + ", has been sent.");
                if (k.trackingNumber() != null && !k.trackingNumber().isBlank()) {
                    intro.add("Tracking number: " + (k.carrier() == null || k.carrier().isBlank() ? "" : k.carrier().trim() + " ")
                            + k.trackingNumber().trim());
                } else if (k.carrier() != null && !k.carrier().isBlank()) {
                    intro.add("Courier: " + k.carrier().trim());
                }
                if (cash && positive(k.cashDue())) {
                    intro.add("Please have " + money(k.cashDue(), currency) + " ready in cash for this package's courier.");
                }
            }
            case PACKAGE_REJECTED -> {
                PackageInfo k = o.pkg();
                subject = "Part of your order #" + o.orderId() + " can't be sent";
                intro.add(sender(k) + " can't send package " + k.number() + " of " + k.count() + " of your order.");
                if (k.rejectReason() != null && !k.rejectReason().isBlank()) {
                    intro.add("Reason: " + k.rejectReason().trim());
                }
                if (cash) {
                    intro.add("You won't pay for these items. Your order's total is now " + money(o.total(), currency) + ".");
                } else if (positive(k.refunded())) {
                    intro.add("We've refunded " + money(k.refunded(), currency)
                            + " to your card. Refunds usually show up within 5 to 10 business days.");
                }
                intro.add("The rest of your order is still on its way.");
            }
            default -> throw new IllegalArgumentException("Unknown order event " + event);
        }
        boolean packageEmail = event == OrderEvent.PACKAGE_SHIPPED || event == OrderEvent.PACKAGE_REJECTED;
        List<Item> shown = packageEmail ? o.pkg().items() : o.items();
        String heading = "Order #" + o.orderId() + (packageEmail ? ", package " + o.pkg().number() + " of " + o.pkg().count() : "");

        List<String[]> totals = new ArrayList<>();
        totals.add(new String[]{"Subtotal", money(o.subtotal(), currency)});
        if (positive(o.discount())) {
            totals.add(new String[]{o.discountCode() == null ? "Discount" : "Discount (" + o.discountCode() + ")",
                    "−" + money(o.discount(), currency)});
        }
        String delivery = o.deliveryType() == null || o.deliveryType().isBlank() ? "Delivery" : o.deliveryType().trim();
        totals.add(new String[]{delivery, positive(o.deliveryCharge()) ? money(o.deliveryCharge(), currency) : "Free"});
        if (positive(o.paymentFee())) {
            totals.add(new String[]{"Cash on delivery fee", money(o.paymentFee(), currency)});
        }
        totals.add(new String[]{"Total", money(o.total(), currency)});
        if (event == OrderEvent.PACKAGE_SHIPPED) {
            totals.clear(); // the order's totals are in its confirmation; this is about one package
        }

        List<String> address = addressLines(o);

        // ---- text ----
        StringBuilder text = new StringBuilder(hi).append("\n\n");
        intro.forEach(line -> text.append(line).append("\n"));
        text.append("\n").append(heading).append("\n");
        for (Item i : shown) {
            text.append("  ").append(i.quantity()).append(" × ").append(i.name())
                    .append(i.option() == null || i.option().isBlank() ? "" : " (" + i.option() + ")")
                    .append("  ").append(money(i.lineTotal(), currency))
                    .append(soldBy(i) == null || packageEmail ? "" : "  sold by " + soldBy(i)).append("\n");
        }
        text.append("\n");
        totals.forEach(t -> text.append(t[0]).append(": ").append(t[1]).append("\n"));
        if (!address.isEmpty()) {
            text.append("\n").append(event == OrderEvent.DELIVERED ? "Delivered to" : "Delivering to").append(":\n");
            address.forEach(line -> text.append("  ").append(line).append("\n"));
        }
        text.append("\n").append(linkLabel).append(": ").append(link).append("\n");
        text.append("\n").append(storeName).append("\n");

        // ---- html ----
        StringBuilder rows = new StringBuilder();
        for (Item i : shown) {
            rows.append("<tr><td style=\"padding:8px 0;border-bottom:1px solid ").append(LINE).append("\">")
                    .append("<strong>").append(esc(i.name())).append("</strong>")
                    .append(i.option() == null || i.option().isBlank() ? ""
                            : "<br><span style=\"color:" + MUTED + "\">" + esc(i.option()) + "</span>")
                    .append(soldBy(i) == null || packageEmail ? ""
                            : "<br><span style=\"color:" + MUTED + "\">Sold by " + esc(soldBy(i)) + "</span>")
                    .append("<br><span style=\"color:").append(MUTED).append("\">").append(i.quantity()).append(" × ")
                    .append(esc(money(i.unitPrice(), currency))).append("</span></td>")
                    .append("<td style=\"padding:8px 0;border-bottom:1px solid ").append(LINE)
                    .append(";text-align:right;vertical-align:top\">").append(esc(money(i.lineTotal(), currency)))
                    .append("</td></tr>");
        }
        for (int t = 0; t < totals.size(); t++) {
            boolean last = t == totals.size() - 1;
            rows.append("<tr><td style=\"padding:4px 0;").append(last ? "font-weight:700" : "color:" + MUTED).append("\">")
                    .append(esc(totals.get(t)[0])).append("</td><td style=\"padding:4px 0;text-align:right;")
                    .append(last ? "font-weight:700" : "").append("\">").append(esc(totals.get(t)[1])).append("</td></tr>");
        }
        StringBuilder body = new StringBuilder();
        body.append(p(esc(hi)));
        intro.forEach(line -> body.append(p(esc(line))));
        body.append("<h2 style=\"font-size:18px;margin:24px 0 8px\">").append(esc(heading)).append("</h2>")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"border-collapse:collapse\">")
                .append(rows).append("</table>");
        if (!address.isEmpty()) {
            body.append("<h3 style=\"font-size:15px;margin:24px 0 4px\">")
                    .append(event == OrderEvent.DELIVERED ? "Delivered to" : "Delivering to").append("</h3>")
                    .append(p(String.join("<br>", address.stream().map(EmailTemplates::esc).toList())));
        }
        body.append(button(link, linkLabel));
        return new RenderedEmail(subject, text.toString(), page(subject, body.toString()));
    }

    // ---- returns ----

    public RenderedEmail returnDecision(ReturnEvent event, ReturnDetails r) {
        String currency = r.currency() == null || r.currency().isBlank() ? defaultCurrency : r.currency();
        boolean cash = "CASH_ON_DELIVERY".equals(r.paymentMethod());
        String hi = "Hi " + (r.firstName() == null || r.firstName().isBlank() ? "there" : r.firstName().trim()) + ",";
        String note = r.storeNote() == null || r.storeNote().isBlank() ? null : r.storeNote().trim();
        String link = publicUrl + "/orders/" + r.orderId();

        String subject;
        List<String> intro = new ArrayList<>();
        switch (event) {
            case APPROVED -> {
                subject = "Your return for order #" + r.orderId() + " is approved";
                intro.add("We've approved your return. Please send the items below back to us; we'll refund you once they arrive.");
                if (note != null) {
                    intro.add("How to send them back: " + note);
                }
            }
            case REJECTED -> {
                subject = "We can't accept your return for order #" + r.orderId();
                intro.add("We've looked at your return request and can't accept it.");
                if (note != null) {
                    intro.add("Reason: " + note);
                }
            }
            case REFUNDED -> {
                subject = "Your return for order #" + r.orderId() + " is complete";
                intro.add("We've received your returned items.");
                if (!positive(r.refund())) {
                    intro.add("No refund was due for this return.");
                } else if (cash) {
                    intro.add("You paid in cash, so we'll pay back " + money(r.refund(), currency)
                            + " in cash or by bank transfer. We'll be in touch to arrange it.");
                } else {
                    intro.add("We've refunded " + money(r.refund(), currency)
                            + " to your card. Refunds usually show up within 5 to 10 business days.");
                }
            }
            default -> throw new IllegalArgumentException("Unknown return event " + event);
        }

        StringBuilder text = new StringBuilder(hi).append("\n\n");
        intro.forEach(line -> text.append(line).append("\n"));
        text.append("\nReturn #").append(r.returnId()).append(" for order #").append(r.orderId()).append("\n");
        for (ReturnItem i : r.items()) {
            text.append("  ").append(i.quantity()).append(" × ").append(i.name())
                    .append(i.option() == null || i.option().isBlank() ? "" : " (" + i.option() + ")").append("\n");
        }
        text.append("\nSee your order: ").append(link).append("\n\n").append(storeName).append("\n");

        StringBuilder rows = new StringBuilder();
        for (ReturnItem i : r.items()) {
            rows.append("<tr><td style=\"padding:8px 0;border-bottom:1px solid ").append(LINE).append("\">")
                    .append("<strong>").append(esc(i.name())).append("</strong>")
                    .append(i.option() == null || i.option().isBlank() ? ""
                            : "<br><span style=\"color:" + MUTED + "\">" + esc(i.option()) + "</span>")
                    .append("</td><td style=\"padding:8px 0;border-bottom:1px solid ").append(LINE)
                    .append(";text-align:right;vertical-align:top;color:").append(MUTED).append("\">× ")
                    .append(i.quantity()).append("</td></tr>");
        }
        StringBuilder body = new StringBuilder(p(esc(hi)));
        intro.forEach(line -> body.append(p(esc(line))));
        body.append("<h2 style=\"font-size:18px;margin:24px 0 8px\">Return #").append(r.returnId())
                .append(" for order #").append(r.orderId()).append("</h2>")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"border-collapse:collapse\">")
                .append(rows).append("</table>")
                .append(button(link, "See your order"));
        return new RenderedEmail(subject, text.toString(), page(subject, body.toString()));
    }

    // ---- back in stock ----

    public RenderedEmail backInStock(StockProduct product) {
        String currency = product.currency() == null || product.currency().isBlank() ? defaultCurrency : product.currency();
        String name = product.name().trim() + (product.option() == null || product.option().isBlank() ? "" : " (" + product.option().trim() + ")");
        String link = publicUrl + "/products/" + product.productId();
        String subject = product.name().trim() + " is back in stock";
        String news = "Good news: " + name + (product.brand() == null || product.brand().isBlank() ? "" : " by " + product.brand().trim())
                + " is back in stock, at " + money(product.price(), currency) + ".";
        String note = "It can sell out again, so don't wait too long. You asked us to tell you when it came back; this "
                + "is the only email you'll get about it.";
        String text = "Hi,\n\n" + news + "\n\nShop it now: " + link + "\n\n" + note + "\n\n" + storeName + "\n";
        String html = page(subject, p("Hi,") + p(esc(news)) + button(link, "Shop it now")
                + "<p style=\"margin:0 0 12px;color:" + MUTED + ";font-size:13px\">" + esc(note) + "</p>");
        return new RenderedEmail(subject, text, html);
    }

    // ---- low stock (for the store's staff) ----

    public RenderedEmail lowStock(int threshold, List<LowStockItem> items, int alreadyLow) {
        String subject = items.size() == 1
                ? "Running low: " + label(items.getFirst())
                : items.size() + " items are running low";
        String lead = "These items are down to " + threshold + " or fewer:";
        String already = alreadyLow == 0 ? null
                : alreadyLow + (alreadyLow == 1 ? " other item was" : " other items were") + " already low (see earlier emails).";
        String note = "You get one email when an item drops this low, and another only if it is restocked and drops "
                + "again. Who gets these is set by LOW_STOCK_EMAILS, and how low by LOW_STOCK_THRESHOLD.";
        String products = publicUrl + "/admin/products";

        StringBuilder text = new StringBuilder("Hi,\n\n").append(lead).append("\n\n");
        StringBuilder rows = new StringBuilder();
        for (LowStockItem i : items) {
            String left = i.stock() == 0 ? "Sold out" : i.stock() + " left";
            String link = publicUrl + "/admin/products/" + i.productId();
            text.append("  ").append(label(i)).append(": ").append(left).append("\n    ").append(link).append("\n");
            rows.append("<tr><td style=\"padding:8px 0;border-bottom:1px solid ").append(LINE).append("\">")
                    .append("<a href=\"").append(esc(link)).append("\" style=\"color:").append(INK).append(";font-weight:700\">")
                    .append(esc(i.name().trim())).append("</a>")
                    .append(i.option() == null || i.option().isBlank() ? ""
                            : "<br><span style=\"color:" + MUTED + "\">" + esc(i.option().trim()) + "</span>")
                    .append("</td><td style=\"padding:8px 0;border-bottom:1px solid ").append(LINE)
                    .append(";text-align:right;vertical-align:top;white-space:nowrap;")
                    .append(i.stock() == 0 ? "color:#B42318;font-weight:700" : "").append("\">").append(esc(left)).append("</td></tr>");
        }
        if (already != null) {
            text.append("\n").append(already).append("\n");
        }
        text.append("\nProducts: ").append(products).append("\n\n").append(note).append("\n\n").append(storeName).append("\n");

        String html = page(subject, p("Hi,") + p(esc(lead))
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"border-collapse:collapse\">"
                + rows + "</table>"
                + (already == null ? "" : "<p style=\"margin:16px 0 0\">" + esc(already) + "</p>")
                + button(products, "Open products")
                + "<p style=\"margin:0 0 12px;color:" + MUTED + ";font-size:13px\">" + esc(note) + "</p>");
        return new RenderedEmail(subject, text.toString(), html);
    }

    private static String label(LowStockItem i) {
        return i.name().trim() + (i.option() == null || i.option().isBlank() ? "" : " (" + i.option().trim() + ")");
    }

    // ---- marketplace shops ----

    public RenderedEmail seller(SellerEmailRequest r) {
        String shop = r.shopName().trim();
        String dashboard = publicUrl + "/seller";
        String shopPage = publicUrl + "/shops/" + r.shopSlug();
        String reason = r.note() == null || r.note().isBlank() ? null : r.note().strip();
        String subject;
        List<String> lines = new ArrayList<>();
        String link;
        String linkLabel;
        String footnote = null;
        switch (r.event()) {
            case APPLIED -> {
                subject = "New seller application: " + shop;
                lines.add(r.ownerUsername().trim() + " applied to sell on " + storeName + " as \"" + shop + "\".");
                lines.add("Their products can't go on sale until you approve the shop.");
                link = publicUrl + "/admin/sellers/" + r.shopId();
                linkLabel = "Review the application";
                footnote = "You get these because your address is in ADMIN_EMAILS.";
            }
            case APPROVED -> {
                subject = "Your shop " + shop + " is open";
                lines.add("Good news: " + storeName + " approved your shop.");
                lines.add("Add your products from your seller dashboard. Shoppers will find them in the store and on "
                        + "your shop page: " + shopPage);
                link = dashboard;
                linkLabel = "Add your products";
            }
            case REJECTED -> {
                subject = "About your shop application: " + shop;
                lines.add(storeName + " can't open your shop as it is.");
                if (reason != null) {
                    lines.add("Reason: " + reason);
                }
                lines.add("You can change your application and send it again.");
                link = publicUrl + "/sell";
                linkLabel = "Update your application";
            }
            case SUSPENDED -> {
                subject = "Your shop " + shop + " is paused";
                lines.add(storeName + " has paused your shop, so shoppers can't see or buy its products for now.");
                if (reason != null) {
                    lines.add("Reason: " + reason);
                }
                lines.add("Your products are kept. If the shop is reinstated, the ones you had on sale come back as they were.");
                link = dashboard;
                linkLabel = "See your shop";
            }
            case REINSTATED -> {
                subject = "Your shop " + shop + " is open again";
                lines.add(storeName + " has reinstated your shop. The products you had on sale are back in the store.");
                link = shopPage;
                linkLabel = "See your shop page";
            }
            case VERIFICATION_SUBMITTED -> {
                subject = "Documents to check: " + shop;
                lines.add(r.ownerUsername().trim() + " sent the documents to verify \"" + shop + "\".");
                lines.add("Check that they match the shop and its owner, then verify the shop or say what is wrong. "
                        + "Verified shops get a badge and can be paid out.");
                link = publicUrl + "/admin/sellers/" + r.shopId();
                linkLabel = "Check the documents";
                footnote = "You get these because your address is in ADMIN_EMAILS.";
            }
            case VERIFIED -> {
                subject = "Your shop " + shop + " is verified";
                lines.add(storeName + " has checked your documents: your shop is verified.");
                lines.add("Shoppers see a Verified badge on your shop page, and you can now ask for payouts.");
                link = shopPage;
                linkLabel = "See your shop page";
            }
            case VERIFICATION_REJECTED -> {
                subject = "About your shop's documents: " + shop;
                lines.add(storeName + " couldn't verify your shop with the documents you sent.");
                if (reason != null) {
                    lines.add("Reason: " + reason);
                }
                lines.add("Add the right documents in your shop settings and send them again.");
                link = publicUrl + "/seller/shop";
                linkLabel = "Open shop settings";
            }
            default -> throw new IllegalArgumentException("Unknown seller event " + r.event());
        }
        StringBuilder text = new StringBuilder("Hi,\n\n");
        StringBuilder html = new StringBuilder(p("Hi,"));
        for (String line : lines) {
            text.append(line).append("\n\n");
            html.append(p(esc(line)));
        }
        text.append(linkLabel).append(": ").append(link).append("\n\n");
        html.append(button(link, linkLabel));
        if (footnote != null) {
            text.append(footnote).append("\n\n");
            html.append("<p style=\"margin:0 0 12px;color:").append(MUTED).append(";font-size:13px\">").append(esc(footnote)).append("</p>");
        }
        text.append(storeName).append("\n");
        return new RenderedEmail(subject, text.toString(), page(subject, html.toString()));
    }

    private String sender(PackageInfo k) {
        return k.seller() == null || k.seller().isBlank() ? storeName : k.seller().trim();
    }

    private static String soldBy(Item i) {
        return i.soldBy() == null || i.soldBy().isBlank() ? null : i.soldBy().trim();
    }

    // ---- a seller's orders ----

    public RenderedEmail sellerOrder(SellerOrderEmailRequest r) {
        String currency = r.currency() == null || r.currency().isBlank() ? defaultCurrency : r.currency();
        String shop = r.shopName().trim();
        String link = publicUrl + "/seller/orders/" + r.subOrderId();
        int units = r.items().stream().mapToInt(Item::quantity).sum();
        String subject;
        String linkLabel;
        List<String> lines = new ArrayList<>();
        if (r.event() == SellerOrderEvent.NEW_ORDER) {
            subject = "New order #" + r.reference() + " for " + shop;
            linkLabel = "Open the order";
            lines.add("You have a new order on " + storeName + ": " + units + (units == 1 ? " item" : " items") + " for "
                    + money(r.itemsTotal(), currency) + ".");
            if (r.city() != null && !r.city().isBlank()) {
                lines.add("It goes to " + r.city().trim()
                        + (r.deliveryType() == null || r.deliveryType().isBlank() ? "" : ", " + r.deliveryType().trim()) + ".");
            }
            lines.add("CASH_ON_DELIVERY".equals(r.paymentMethod())
                    ? "Cash on delivery: your courier collects " + money(r.cashToCollect(), currency) + " from the customer."
                    : "The customer has paid by card.");
            lines.add("Accept it in your seller panel, then pack it and send it. If you can't send it, reject it there "
                    + "with the reason, so the customer knows straight away"
                    + ("CASH_ON_DELIVERY".equals(r.paymentMethod()) ? "." : " and is refunded."));
        } else {
            subject = "Order #" + r.reference() + " was cancelled";
            linkLabel = "See the order";
            lines.add("Please don't send order #" + r.reference() + ": it was cancelled.");
            if (r.note() != null && !r.note().isBlank()) {
                lines.add("Reason: " + r.note().strip());
            }
            lines.add("Its items are back in your shop's stock.");
        }
        StringBuilder text = new StringBuilder("Hi " + shop + ",\n\n");
        StringBuilder html = new StringBuilder(p(esc("Hi " + shop + ",")));
        for (String line : lines) {
            text.append(line).append("\n\n");
            html.append(p(esc(line)));
        }
        text.append("Order #").append(r.reference()).append("\n");
        StringBuilder rows = new StringBuilder();
        for (Item i : r.items()) {
            text.append("  ").append(i.quantity()).append(" × ").append(i.name())
                    .append(i.option() == null || i.option().isBlank() ? "" : " (" + i.option() + ")").append("\n");
            rows.append("<tr><td style=\"padding:8px 0;border-bottom:1px solid ").append(LINE).append("\">")
                    .append("<strong>").append(esc(i.name())).append("</strong>")
                    .append(i.option() == null || i.option().isBlank() ? ""
                            : "<br><span style=\"color:" + MUTED + "\">" + esc(i.option()) + "</span>")
                    .append("</td><td style=\"padding:8px 0;border-bottom:1px solid ").append(LINE)
                    .append(";text-align:right;vertical-align:top\">× ").append(i.quantity()).append("</td></tr>");
        }
        html.append("<h2 style=\"font-size:18px;margin:24px 0 8px\">Order #").append(esc(r.reference())).append("</h2>")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"border-collapse:collapse\">")
                .append(rows).append("</table>");
        text.append("\n").append(linkLabel).append(": ").append(link).append("\n\n").append(storeName).append("\n");
        html.append(button(link, linkLabel));
        return new RenderedEmail(subject, text.toString(), page(subject, html.toString()));
    }

    // ---- a shop's payouts ----

    public RenderedEmail payout(PayoutEmailRequest r) {
        String currency = r.currency() == null || r.currency().isBlank() ? defaultCurrency : r.currency();
        String shop = r.shopName() == null || r.shopName().isBlank() ? "A shop" : r.shopName().strip();
        String amount = money(r.amount(), currency);
        String account = (r.bankName() == null || r.bankName().isBlank() ? "the bank account" : r.bankName().strip())
                + (r.accountLast4() == null || r.accountLast4().isBlank() ? "" : " •••• " + r.accountLast4());
        String subject;
        String hi;
        String link;
        String linkLabel;
        List<String> lines = new ArrayList<>();
        switch (r.event()) {
            case REQUESTED -> {
                subject = "Payout request from " + shop + ": " + amount;
                hi = "Hello,";
                lines.add(shop + " asked to be paid " + amount + " to " + account + ".");
                lines.add("Send it by bank transfer, then record it with the transfer's reference in Admin > Finance. "
                        + "If it can't be paid, reject it with the reason: the money goes back on the shop's balance.");
                link = publicUrl + "/admin/finance/payouts/" + r.payoutId();
                linkLabel = "Open the payout";
            }
            case PAID -> {
                subject = "You've been paid " + amount;
                hi = "Hi " + shop + ",";
                lines.add(storeName + " has sent " + amount + " to " + account + ".");
                if (r.transferReference() != null && !r.transferReference().isBlank()) {
                    lines.add("Transfer reference: " + r.transferReference().strip());
                }
                if (r.note() != null && !r.note().isBlank()) {
                    lines.add("Note from the store: " + r.note().strip());
                }
                lines.add("Banks can take a few working days to show a transfer.");
                link = publicUrl + "/seller/finance";
                linkLabel = "See your balance";
            }
            default -> {
                subject = "Your payout request of " + amount + " wasn't paid";
                hi = "Hi " + shop + ",";
                lines.add(storeName + " didn't pay your request of " + amount + ".");
                if (r.note() != null && !r.note().isBlank()) {
                    lines.add("Reason: " + r.note().strip());
                }
                lines.add("The money is back on your balance. Check your bank details, then ask again.");
                link = publicUrl + "/seller/finance";
                linkLabel = "See your balance";
            }
        }
        StringBuilder text = new StringBuilder(hi).append("\n\n");
        StringBuilder html = new StringBuilder(p(esc(hi)));
        for (String line : lines) {
            text.append(line).append("\n\n");
            html.append(p(esc(line)));
        }
        text.append(linkLabel).append(": ").append(link).append("\n\n").append(storeName).append("\n");
        html.append(button(link, linkLabel));
        return new RenderedEmail(subject, text.toString(), page(subject, html.toString()));
    }

    // ---- password reset ----

    public RenderedEmail passwordReset(String firstName, String token, Instant expiresAt) {
        String link = publicUrl + "/reset-password?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        long minutes = Math.max(1, Math.round(Duration.between(Instant.now(), expiresAt).toSeconds() / 60.0));
        String hi = "Hi " + (firstName == null || firstName.isBlank() ? "there" : firstName.trim()) + ",";
        String subject = "Reset your " + storeName + " password";
        String ask = "Someone asked to reset the password for your " + storeName + " account. If it was you, choose a new password:";
        String note = "The link works once and expires in " + minutes + " minutes. If you didn't ask for this, you can "
                + "ignore this email: your password stays the same.";
        String text = hi + "\n\n" + ask + "\n" + link + "\n\n" + note + "\n\n" + storeName + "\n";
        String html = page(subject, p(esc(hi)) + p(esc(ask)) + button(link, "Choose a new password") + p(esc(note))
                + "<p style=\"color:" + MUTED + ";font-size:13px;word-break:break-all\">If the button doesn't work, "
                + "copy this address into your browser:<br>" + esc(link) + "</p>");
        return new RenderedEmail(subject, text, html);
    }

    // ---- helpers ----

    private String page(String title, String content) {
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\">"
                + "<title>" + esc(title) + "</title></head>"
                + "<body style=\"margin:0;background:#F4F6F8;font-family:Segoe UI,Helvetica,Arial,sans-serif;color:" + INK + "\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\"><tr><td align=\"center\" style=\"padding:24px 12px\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:560px;background:#ffffff;border:1px solid " + LINE + ";border-radius:8px\">"
                + "<tr><td style=\"padding:20px 28px;border-bottom:3px dashed " + STITCH + ";font-size:20px;font-weight:700\">" + esc(storeName) + "</td></tr>"
                + "<tr><td style=\"padding:24px 28px;font-size:15px;line-height:1.5\">" + content + "</td></tr>"
                + "</table></td></tr></table></body></html>";
    }

    private static String p(String html) {
        return "<p style=\"margin:0 0 12px\">" + html + "</p>";
    }

    private static String button(String href, String label) {
        return "<p style=\"margin:24px 0\"><a href=\"" + esc(href) + "\" style=\"background:" + INK
                + ";color:#ffffff;text-decoration:none;padding:12px 20px;border-radius:6px;font-weight:700;display:inline-block\">"
                + esc(label) + "</a></p>";
    }

    private static List<String> addressLines(OrderDetails o) {
        List<String> lines = new ArrayList<>();
        String name = ((o.firstName() == null ? "" : o.firstName().trim()) + " "
                + (o.lastName() == null ? "" : o.lastName().trim())).trim();
        Address a = o.address();
        if (a == null || a.line1() == null || a.line1().isBlank()) {
            return lines;
        }
        if (!name.isEmpty()) {
            lines.add(name);
        }
        lines.add(a.line1().trim());
        if (a.line2() != null && !a.line2().isBlank()) {
            lines.add(a.line2().trim());
        }
        lines.add(String.join(" ", List.of(
                (a.city() == null ? "" : a.city().trim()) + (a.state() == null || a.state().isBlank() ? "" : ","),
                a.state() == null ? "" : a.state().trim(),
                a.zip() == null ? "" : a.zip().trim())).replaceAll("\\s+", " ").trim());
        return lines;
    }

    private static boolean positive(BigDecimal value) {
        return value != null && value.signum() > 0;
    }

    static String money(BigDecimal amount, String currencyCode) {
        NumberFormat format = NumberFormat.getCurrencyInstance(Locale.US);
        try {
            format.setCurrency(Currency.getInstance(currencyCode.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            // unknown code: keep dollars formatting but show the code
            return currencyCode.toUpperCase(Locale.ROOT) + " " + (amount == null ? "0.00" : amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString());
        }
        return format.format(amount == null ? BigDecimal.ZERO : amount);
    }

    static String esc(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(value.length());
        for (char c : value.toCharArray()) {
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
