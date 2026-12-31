import Box from '@mui/material/Box';
import Link from '@mui/material/Link';
import Typography from '@mui/material/Typography';
import OrderPackages from './OrderPackages';
import { showsPackages } from '../utils/packages';
import ProductImage from './ProductImage';
import { FulfillmentChip, PaymentChip } from './StatusChip';
import { dateTime, money } from '../utils/format';

function Row({ label, value, strong }) {
  return (
    <Box sx={{ display: 'flex', justifyContent: 'space-between', py: 0.5 }}>
      <Typography sx={{ fontWeight: strong ? 700 : 400 }}>{label}</Typography>
      <Typography sx={{ fontWeight: strong ? 700 : 500 }}>{value}</Typography>
    </Box>
  );
}

function ItemRow({ item: i, currency, action }) {
  return (
    <Box component="li" sx={{ display: 'grid', gridTemplateColumns: '64px 1fr auto', gap: 2, py: 1.5, borderBottom: 1, borderColor: 'divider' }}>
      <ProductImage src={i.imageUrl} alt="" sx={{ borderRadius: 1 }} />
      <Box>
        <Typography variant="body2" sx={{ color: 'text.secondary' }}>{i.brand}</Typography>
        <Typography sx={{ fontWeight: 600 }}>{i.productName}</Typography>
        {(i.color || i.size) && (
          <Typography variant="body2" sx={{ fontWeight: 600 }}>{[i.color, i.size].filter(Boolean).join(', ')}</Typography>
        )}
        <Typography variant="body2" sx={{ color: 'text.secondary' }}>{i.quantity} × {money(i.unitPrice, currency)}</Typography>
        {action}
      </Box>
      <Typography sx={{ fontWeight: 600 }}>{money(i.lineTotal, currency)}</Typography>
    </Box>
  );
}

/**
 * Everything a customer (or admin) needs to know about one order. An order with marketplace shops' items is shown
 * package by package. storeLabels: the store's words for package steps (admins), not the customer's.
 * itemAction(item, delivered): something to show under an item, such as a link to review it.
 */
export default function OrderSummary({ order, storeLabels = false, itemAction }) {
  const packages = showsPackages(order);
  const a = order.shippingAddress;
  return (
    <Box>
      <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap', mb: 3 }}>
        <PaymentChip status={order.paymentStatus} />
        <FulfillmentChip status={order.fulfillmentStatus} />
      </Box>

      {order.cancelReason && (
        <Typography sx={{ mb: 2, color: 'error.main', fontWeight: 600 }}>{order.cancelReason}</Typography>
      )}
      {order.paymentFailed && order.failureReason && (
        <Typography sx={{ mb: 2, color: 'error.main', fontWeight: 600 }}>{order.failureReason}</Typography>
      )}
      {order.trackingNumber && !packages && (
        <Typography sx={{ mb: 2 }}>
          Tracking: <strong>{order.carrier ? `${order.carrier} ` : ''}{order.trackingNumber}</strong>
        </Typography>
      )}

      {packages ? (
        <OrderPackages order={order} storeLabels={storeLabels}
          renderItem={(item, _i, pkg) => (
            <ItemRow key={`${item.productId}:${item.variantId ?? ''}`} item={item} currency={order.currency}
              action={itemAction?.(item, pkg.status === 'DELIVERED')} />
          )} />
      ) : (
        <Box component="ul" sx={{ listStyle: 'none', p: 0, m: 0, borderTop: 1, borderColor: 'divider' }}>
          {order.items.map((i) => (
            <ItemRow key={`${i.productId}:${i.variantId ?? ''}`} item={i} currency={order.currency}
              action={itemAction?.(i, order.fulfillmentStatus === 'DELIVERED')} />
          ))}
        </Box>
      )}

      <Box sx={{ mt: 2, maxWidth: 360, ml: 'auto' }}>
        <Row label="Subtotal" value={money(order.subtotal, order.currency)} />
        {Number(order.discount) > 0 && (
          <Row label={order.discountCode ? `Discount (${order.discountCode})` : 'Discount'} value={`−${money(order.discount, order.currency)}`} />
        )}
        <Row label="Delivery" value={Number(order.deliveryCharge) === 0 ? 'Free' : money(order.deliveryCharge, order.currency)} />
        {Number(order.paymentFee) > 0 && <Row label="Cash on delivery fee" value={money(order.paymentFee, order.currency)} />}
        <Row label="Total" value={money(order.total, order.currency)} strong />
        {Number(order.refunded) > 0 && <Row label="Refunded" value={`−${money(order.refunded, order.currency)}`} />}
      </Box>

      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 3, mt: 3 }}>
        <Box>
          <Typography variant="h6" sx={{ mb: 0.5 }}>Delivery</Typography>
          <Typography variant="body2">{a.firstName} {a.lastName}</Typography>
          <Typography variant="body2">{a.addressLine1}{a.addressLine2 ? `, ${a.addressLine2}` : ''}</Typography>
          <Typography variant="body2">{a.city}, {a.stateCode} {a.zipCode}</Typography>
          <Typography variant="body2" sx={{ color: 'text.secondary', mt: 0.5 }}>{order.deliveryType}</Typography>
        </Box>
        <Box>
          <Typography variant="h6" sx={{ mb: 0.5 }}>Payment</Typography>
          {order.paymentMethod === 'CASH_ON_DELIVERY' ? (
            <>
              <Typography variant="body2">Cash on delivery</Typography>
              {order.paymentStatus === 'CASH_DUE' && order.fulfillmentStatus !== 'CANCELLED' && (
                <Typography variant="body2" sx={{ fontWeight: 600 }}>{money(order.total, order.currency)} to pay when it arrives</Typography>
              )}
            </>
          ) : order.card ? (
            <Typography variant="body2" sx={{ textTransform: 'capitalize' }}>
              {order.card.brand} ending {order.card.last4}
            </Typography>
          ) : (
            <Typography variant="body2" sx={{ color: 'text.secondary' }}>Not paid</Typography>
          )}
          {order.paidAt && <Typography variant="body2" sx={{ color: 'text.secondary' }}>Paid {dateTime(order.paidAt)}</Typography>}
          {order.receiptUrl && <Link href={order.receiptUrl} target="_blank" rel="noopener noreferrer" variant="body2">View receipt</Link>}
        </Box>
      </Box>
    </Box>
  );
}
