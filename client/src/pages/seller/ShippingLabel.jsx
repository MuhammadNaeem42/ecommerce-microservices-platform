import { Link as RouterLink, useParams } from 'react-router';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Skeleton from '@mui/material/Skeleton';
import Typography from '@mui/material/Typography';
import PrintOutlined from '@mui/icons-material/PrintOutlined';
import { errorMessage } from '../../api/api';
import { useGetMyShopQuery, useGetSellerOrderQuery } from '../../api/sellerApi';
import { STORE_NAME } from '../../config';
import { code128Bars } from '../../utils/code128';
import { money } from '../../utils/format';

/** The order number as a Code 128 barcode, so a courier or a packing table scanner can read it. */
export function Barcode({ value, height = 56 }) {
  const { bars, total } = code128Bars(value);
  return (
    <svg role="img" aria-label={`Barcode ${value}`} viewBox={`0 0 ${total} ${height}`} width="100%" height={height}
      preserveAspectRatio="none" style={{ display: 'block', shapeRendering: 'crispEdges' }}>
      <rect width={total} height={height} fill="#fff" />
      {bars.map((b) => <rect key={b.x} x={b.x} width={b.width} height={height} fill="#000" />)}
    </svg>
  );
}

const section = { px: 2, py: 1.5, borderBottom: '2px solid #000' };
const small = { fontSize: 12, lineHeight: 1.3 };

/**
 * A 4 × 6 inch shipping label with the packing list, for one of the seller's orders. It prints on its own (no
 * panel around it); the buttons are for the screen only.
 */
export default function ShippingLabel() {
  const { id } = useParams();
  const { data: order, isLoading, error } = useGetSellerOrderQuery(id);
  const { data: shop } = useGetMyShopQuery();

  if (isLoading) return <Box sx={{ p: 4 }}><Skeleton variant="rectangular" width={384} height={576} /></Box>;
  if (error) return <Box sx={{ p: 4 }}><Alert severity="error">{error.status === 404 ? 'Order not found.' : errorMessage(error)}</Alert></Box>;

  const a = order.shipTo;
  const stopped = order.status === 'REJECTED' || order.status === 'CANCELLED';
  const cash = order.paymentMethod === 'CASH_ON_DELIVERY' && order.cashToCollect != null;
  const units = order.items.reduce((n, i) => n + i.quantity, 0);

  return (
    <Box sx={{ minHeight: '100vh', bgcolor: 'background.default', py: 4, px: 2, '@media print': { p: 0, bgcolor: '#fff', minHeight: 0 } }}>
      <style>{'@page { size: 4in 6in; margin: 0 } @media print { body { background: #fff } }'}</style>
      <Box sx={{ display: 'flex', gap: 1, justifyContent: 'center', mb: 3, '@media print': { display: 'none' } }}>
        <Button variant="contained" startIcon={<PrintOutlined />} onClick={() => window.print()} disabled={stopped}>Print</Button>
        <Button component={RouterLink} to={`/seller/orders/${order.id}`}>Back to the order</Button>
      </Box>
      {stopped && (
        <Alert severity="warning" sx={{ maxWidth: 384, mx: 'auto', mb: 2, '@media print': { display: 'none' } }}>
          This order was {order.status === 'REJECTED' ? 'rejected' : 'cancelled'}: don't send it.
        </Alert>
      )}
      <Box component="article" aria-label={`Shipping label for order ${order.reference}`}
        sx={{ width: '4in', minHeight: '6in', mx: 'auto', bgcolor: '#fff', color: '#000', border: '2px solid #000',
          fontFamily: 'Arial, Helvetica, sans-serif', display: 'flex', flexDirection: 'column',
          '@media print': { border: 0, width: '4in', height: '6in', overflow: 'hidden' } }}>
        <Box sx={section}>
          <Typography sx={small}>From</Typography>
          <Typography sx={{ fontWeight: 700, fontSize: 15 }}>{shop?.name ?? 'Your shop'}</Typography>
          <Typography sx={small}>Sold on {STORE_NAME}</Typography>
        </Box>
        <Box sx={{ ...section, py: 2 }}>
          <Typography sx={small}>To</Typography>
          <Typography sx={{ fontWeight: 700, fontSize: 22, lineHeight: 1.2 }}>{a.firstName} {a.lastName}</Typography>
          {a.addressLine1 && <>
            <Typography sx={{ fontSize: 17, lineHeight: 1.3 }}>{a.addressLine1}</Typography>
            {a.addressLine2 && <Typography sx={{ fontSize: 17, lineHeight: 1.3 }}>{a.addressLine2}</Typography>}
            <Typography sx={{ fontSize: 17, lineHeight: 1.3, fontWeight: 700 }}>{a.city}, {a.stateCode} {a.zipCode}</Typography>
            <Typography sx={{ fontSize: 15, mt: 0.5 }}>Phone {a.phoneNumber}</Typography>
          </>}
        </Box>
        <Box sx={{ ...section, display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 2,
          ...(cash && { bgcolor: '#000', color: '#fff', WebkitPrintColorAdjust: 'exact', printColorAdjust: 'exact' }) }}>
          <Typography sx={{ fontWeight: 700, fontSize: 15 }}>{cash ? 'Cash on delivery: collect' : 'Paid online'}</Typography>
          <Typography sx={{ fontWeight: 800, fontSize: 22 }}>{cash ? money(order.cashToCollect, order.currency) : 'Nothing to collect'}</Typography>
        </Box>
        <Box sx={section}>
          <Barcode value={order.reference} />
          <Box sx={{ display: 'flex', justifyContent: 'space-between', mt: 0.5 }}>
            <Typography sx={{ fontWeight: 700, fontSize: 15 }}>Order #{order.reference}</Typography>
            <Typography sx={small}>{order.deliveryType?.replace(/\s*\(.*\)$/, '')}</Typography>
          </Box>
        </Box>
        <Box sx={{ px: 2, py: 1.5, flex: 1 }}>
          <Typography sx={{ ...small, mb: 0.5 }}>Packing list, {units} {units === 1 ? 'item' : 'items'}</Typography>
          <Box component="ul" sx={{ listStyle: 'none', p: 0, m: 0 }}>
            {order.items.map((i) => (
              <Typography component="li" key={`${i.productId}:${i.variantId ?? ''}`} sx={{ display: 'flex', gap: 1, alignItems: 'baseline', ...small, fontSize: 13 }}>
                <Box component="span" aria-hidden sx={{ width: 10, height: 10, border: '1.5px solid #000', flexShrink: 0, position: 'relative', top: 1 }} />
                <span><strong>{i.quantity} ×</strong> {i.productName}{i.color || i.size ? ` (${[i.color, i.size].filter(Boolean).join(', ')})` : ''}</span>
              </Typography>
            ))}
          </Box>
        </Box>
      </Box>
    </Box>
  );
}
