import { Link as RouterLink } from 'react-router';
import Box from '@mui/material/Box';
import Link from '@mui/material/Link';
import Typography from '@mui/material/Typography';
import { PackageChip } from './StatusChip';
import { STORE_NAME } from '../config';
import { customerPackageLabel, money } from '../utils/format';
import { senderName } from '../utils/packages';


function Sender({ pkg, linkShops }) {
  if (!pkg.seller) return STORE_NAME;
  return linkShops ? <Link component={RouterLink} to={`/shops/${pkg.seller.slug}`}>{pkg.seller.name}</Link> : pkg.seller.name;
}

/**
 * An order's items, one section per package, each with who sends it, where it is and its tracking number.
 * renderItem(item, index, package) draws one item of a package. labels: customer (default) or store words for the statuses.
 */
export default function OrderPackages({ order, renderItem, linkShops = true, storeLabels = false }) {
  const count = order.packages.length;
  const cash = order.paymentMethod === 'CASH_ON_DELIVERY';
  return (
    <Box sx={{ display: 'grid', gap: 2.5 }}>
      {order.packages.map((p) => {
        const tracking = [p.carrier, p.trackingNumber].filter(Boolean).join(' ');
        const stopped = p.status === 'REJECTED' || p.status === 'CANCELLED';
        return (
          <Box component="section" key={p.id ?? p.number} aria-label={`Package ${p.number} of ${count}`}>
            <Box sx={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', justifyContent: 'space-between', gap: 1,
              pb: 1, borderBottom: 1, borderColor: 'divider' }}>
              <Typography sx={{ fontWeight: 700 }}>
                {count > 1 ? `Package ${p.number} of ${count}` : 'Package'}
                <Typography component="span" sx={{ color: 'text.secondary', fontWeight: 400 }}>
                  {' from '}<Sender pkg={p} linkShops={linkShops} />
                </Typography>
              </Typography>
              <PackageChip status={p.status} label={storeLabels ? undefined : customerPackageLabel(p.status)} />
            </Box>
            {tracking && !stopped && (
              <Typography variant="body2" sx={{ mt: 1 }}>Tracking: <strong>{tracking}</strong></Typography>
            )}
            {p.status === 'REJECTED' && (
              <Typography variant="body2" sx={{ mt: 1, color: 'error.main' }}>
                {senderName(p)} couldn't send this{p.rejectReason ? `: ${p.rejectReason.replace(/[.!?]+$/, '')}` : ''}.
                {p.refunded != null && Number(p.refunded) > 0 && (cash
                  ? ` ${money(p.refunded, order.currency)} was taken off the total.`
                  : ` ${money(p.refunded, order.currency)} was refunded.`)}
              </Typography>
            )}
            <Box component="ul" sx={{ listStyle: 'none', p: 0, m: 0, opacity: stopped ? 0.6 : 1 }}>
              {p.items.map((item, i) => renderItem(item, i, p))}
            </Box>
          </Box>
        );
      })}
    </Box>
  );
}
