import { useMemo, useState } from 'react';
import { Link as RouterLink } from 'react-router';
import { LineChart, lineClasses } from '@mui/x-charts/LineChart';
import { chartsGridClasses } from '@mui/x-charts/ChartsGrid';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Link from '@mui/material/Link';
import Paper from '@mui/material/Paper';
import Skeleton from '@mui/material/Skeleton';
import Table from '@mui/material/Table';
import TableBody from '@mui/material/TableBody';
import TableCell from '@mui/material/TableCell';
import TableHead from '@mui/material/TableHead';
import TableRow from '@mui/material/TableRow';
import ToggleButton from '@mui/material/ToggleButton';
import ToggleButtonGroup from '@mui/material/ToggleButtonGroup';
import Typography from '@mui/material/Typography';
import CheckCircle from '@mui/icons-material/CheckCircle';
import RadioButtonUnchecked from '@mui/icons-material/RadioButtonUnchecked';
import { useGetBannersQuery, useGetInventoryQuery, useGetTaxonomyQuery } from '../../api/catalogApi';
import { useGetAdminOrdersQuery, useGetPaymentConfigQuery, useGetSalesStatsQuery } from '../../api/paymentApi';
import { useGetUserStatsQuery } from '../../api/authApi';
import { errorMessage } from '../../api/api';
import ProductImage from '../../components/ProductImage';
import { FulfillmentChip } from '../../components/StatusChip';
import { dateTime, money } from '../../utils/format';
import { palette } from '../../theme';
import { PageHeader, StatTile } from './common';

const RANGES = [7, 30, 90];
const TIME_ZONE = Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';
const compactMoney = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD', notation: 'compact', maximumFractionDigits: 1 });
const dayLabel = new Intl.DateTimeFormat('en-US', { month: 'short', day: 'numeric' });
const dayLabelLong = new Intl.DateTimeFormat('en-US', { weekday: 'short', month: 'short', day: 'numeric' });

/** "2026-12-25" as a local date, so the axis never shifts a day for viewers west of UTC. */
const toDate = (iso) => {
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(y, m - 1, d);
};

/** Shown until the store has everything it needs to take orders. */
function SetupChecklist() {
  const { data: departments } = useGetTaxonomyQuery('departments');
  const { data: categories } = useGetTaxonomyQuery('categories');
  const { data: brands } = useGetTaxonomyQuery('brands');
  const { data: inventory } = useGetInventoryQuery();
  const { data: banners } = useGetBannersQuery();
  const { data: payment } = useGetPaymentConfigQuery();
  if (!departments || !categories || !brands || !inventory || !banners || !payment) return null;

  const steps = [
    { done: departments.length > 0 && categories.length > 0 && brands.length > 0, label: 'Create departments, categories and brands', to: '/admin/catalog', action: 'Catalog setup' },
    { done: inventory.active > 0, label: 'Add a product with photos, a price and stock', to: '/admin/products/new', action: 'Add product' },
    { done: banners.some((b) => b.active), label: 'Add a home page banner (optional)', to: '/admin/homepage', action: 'Homepage' },
    { done: payment.enabled || payment.cashOnDelivery?.enabled, label: 'Turn on a way to pay: connect Stripe (STRIPE_SECRET_KEY and STRIPE_PUBLISHABLE_KEY) or allow cash on delivery (COD_ENABLED)' },
  ];
  if (steps.every((s) => s.done)) return null;

  return (
    <Paper variant="outlined" sx={{ p: 3, mb: 4, borderLeft: `4px solid ${palette.stitch}` }}>
      <Typography variant="h3" component="h2">Get the store ready</Typography>
      <Typography sx={{ color: 'text.secondary', mt: 0.5, mb: 2 }}>The store is live as soon as these are done.</Typography>
      <Box component="ol" sx={{ listStyle: 'none', p: 0, m: 0, display: 'grid', gap: 1.25 }}>
        {steps.map((s) => (
          <Box component="li" key={s.label} sx={{ display: 'flex', alignItems: 'center', gap: 1.5, flexWrap: 'wrap' }}>
            {s.done ? <CheckCircle sx={{ color: 'success.main' }} titleAccess="Done" /> : <RadioButtonUnchecked sx={{ color: 'text.secondary' }} titleAccess="Not done" />}
            <Typography sx={{ color: s.done ? 'text.secondary' : 'text.primary', textDecoration: s.done ? 'line-through' : 'none' }}>{s.label}</Typography>
            {!s.done && s.to && <Button size="small" component={RouterLink} to={s.to}>{s.action}</Button>}
          </Box>
        ))}
      </Box>
    </Paper>
  );
}

function SalesChart({ daily, days }) {
  const [showTable, setShowTable] = useState(false);
  const points = useMemo(() => daily.map((d) => ({ date: toDate(d.date), revenue: Number(d.revenue), orders: d.orders })), [daily]);

  return (
    <Box>
      <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', gap: 2, flexWrap: 'wrap' }}>
        <Box>
          <Typography variant="h4" component="h3">Daily net sales</Typography>
          <Typography variant="body2" sx={{ color: 'text.secondary' }}>By payment date, after refunds, last {days} days ({TIME_ZONE})</Typography>
        </Box>
        <Button size="small" onClick={() => setShowTable((v) => !v)} aria-expanded={showTable}>
          {showTable ? 'Hide table' : 'Show as table'}
        </Button>
      </Box>
      <Box
        sx={{
          height: 300, mt: 1,
          [`& .${lineClasses.line}`]: { strokeWidth: 2, strokeLinejoin: 'round', strokeLinecap: 'round' },
          [`& .${lineClasses.area}`]: { fillOpacity: 0.1 },
          [`& .${chartsGridClasses.line}`]: { stroke: palette.line, strokeDasharray: 'none' },
          '& .MuiChartsAxis-line, & .MuiChartsAxis-tick': { stroke: palette.line },
          '& .MuiChartsAxis-tickLabel': { fill: palette.muted, fontVariantNumeric: 'tabular-nums' },
        }}
      >
        <LineChart
          dataset={points}
          xAxis={[{
            dataKey: 'date', scaleType: 'time',
            valueFormatter: (d, ctx) => (ctx.location === 'tooltip' ? dayLabelLong.format(d) : dayLabel.format(d)),
            tickNumber: days <= 7 ? 7 : 6,
          }]}
          yAxis={[{ valueFormatter: (v) => compactMoney.format(v), min: 0, width: 64 }]}
          series={[{
            dataKey: 'revenue', label: 'Net sales', area: true, showMark: false, curve: 'linear', color: palette.chart,
            valueFormatter: (v) => money(v),
          }]}
          grid={{ horizontal: true }}
          axisHighlight={{ x: 'line' }}
          hideLegend
          margin={{ top: 12, right: 16, bottom: 8, left: 8 }}
        />
      </Box>
      {showTable && (
        <Box sx={{ maxHeight: 320, overflow: 'auto', mt: 2, border: 1, borderColor: 'divider', borderRadius: 1 }}>
          <Table size="small" stickyHeader aria-label="Daily net sales">
            <TableHead><TableRow><TableCell>Date</TableCell><TableCell align="right">Orders</TableCell><TableCell align="right">Net sales</TableCell></TableRow></TableHead>
            <TableBody>
              {[...points].reverse().map((p) => (
                <TableRow key={p.date.toISOString()}>
                  <TableCell>{dayLabelLong.format(p.date)}</TableCell>
                  <TableCell align="right" sx={{ fontVariantNumeric: 'tabular-nums' }}>{p.orders}</TableCell>
                  <TableCell align="right" sx={{ fontVariantNumeric: 'tabular-nums' }}>{money(p.revenue)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Box>
      )}
    </Box>
  );
}

function Sales() {
  const [days, setDays] = useState(30);
  const { data: stats, isLoading, isFetching, error } = useGetSalesStatsQuery({ days, timeZone: TIME_ZONE });

  return (
    <Box component="section" aria-labelledby="sales-heading" sx={{ mb: 5 }}>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 2, mb: 2, flexWrap: 'wrap' }}>
        <Typography id="sales-heading" variant="h3" component="h2">Sales</Typography>
        <ToggleButtonGroup size="small" exclusive value={days} onChange={(_e, v) => v && setDays(v)} aria-label="Date range">
          {RANGES.map((r) => <ToggleButton key={r} value={r} sx={{ px: 1.5 }}>Last {r} days</ToggleButton>)}
        </ToggleButtonGroup>
      </Box>
      {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      {isLoading && <Skeleton variant="rectangular" height={420} />}
      {stats && (
        <Box sx={{ opacity: isFetching ? 0.6 : 1, transition: 'opacity 150ms' }}>
          <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: 'minmax(240px, 1.2fr) repeat(3, 1fr)' }, gap: 2, mb: 2 }}>
            <Paper variant="outlined" sx={{ p: 2 }}>
              <Typography variant="body2" sx={{ color: 'text.secondary' }}>Net sales</Typography>
              <Typography sx={{ fontSize: { xs: '2.5rem', md: '3rem' }, fontWeight: 650, lineHeight: 1.1, mt: 0.5 }}>{money(stats.netSales)}</Typography>
              <Typography variant="body2" sx={{ color: 'text.secondary', mt: 0.5 }}>
                {money(stats.grossSales)} taken, {money(stats.refunds)} refunded
              </Typography>
            </Paper>
            <StatTile label="Paid orders" value={stats.orders.toLocaleString('en-US')} />
            <StatTile label="Average order value" value={money(stats.averageOrderValue)} />
            <StatTile label="Refunded" value={money(stats.refunds)} />
          </Box>
          <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', lg: '2fr 1fr' }, gap: 2 }}>
            <Paper variant="outlined" sx={{ p: 2.5 }}>
              {stats.orders === 0 ? (
                <Box sx={{ py: 8, textAlign: 'center' }}>
                  <Typography variant="h4" component="h3">No paid orders in the last {days} days</Typography>
                  <Typography sx={{ color: 'text.secondary', mt: 0.5 }}>Daily sales appear here once customers check out.</Typography>
                </Box>
              ) : <SalesChart daily={stats.daily} days={days} />}
            </Paper>
            <Paper variant="outlined" sx={{ p: 2.5 }}>
              <Typography variant="h4" component="h3">Top products</Typography>
              <Typography variant="body2" sx={{ color: 'text.secondary', mb: 1.5 }}>By units sold, last {days} days, cancelled orders left out</Typography>
              {stats.topProducts.length === 0 ? (
                <Typography sx={{ color: 'text.secondary' }}>Nothing sold yet.</Typography>
              ) : (
                <Table size="small">
                  <TableHead><TableRow><TableCell>Product</TableCell><TableCell align="right">Units</TableCell><TableCell align="right">Sales</TableCell></TableRow></TableHead>
                  <TableBody>
                    {stats.topProducts.map((p) => (
                      <TableRow key={p.productId}>
                        <TableCell>
                          <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.25 }}>
                            <Box sx={{ width: 32, flexShrink: 0 }}><ProductImage src={p.imageUrl} alt="" sx={{ borderRadius: 0.5 }} /></Box>
                            <Link component={RouterLink} to={`/admin/products/${p.productId}`} color="inherit" underline="hover" sx={{ fontWeight: 600 }}>{p.name}</Link>
                          </Box>
                        </TableCell>
                        <TableCell align="right" sx={{ fontVariantNumeric: 'tabular-nums' }}>{p.quantity}</TableCell>
                        <TableCell align="right" sx={{ fontVariantNumeric: 'tabular-nums' }}>{money(p.revenue)}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              )}
            </Paper>
          </Box>
        </Box>
      )}
    </Box>
  );
}

function NeedsAttention() {
  const { data: inventory } = useGetInventoryQuery();
  const { data: stats } = useGetSalesStatsQuery({ days: 30, timeZone: TIME_ZONE });
  const { data: users } = useGetUserStatsQuery();
  const { data: payment } = useGetPaymentConfigQuery();
  const showCash = payment?.cashOnDelivery?.enabled || stats?.cashDueOrders > 0;
  return (
    <Box component="section" aria-labelledby="now-heading" sx={{ mb: 5 }}>
      <Typography id="now-heading" variant="h3" component="h2" sx={{ mb: 2 }}>Right now</Typography>
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr 1fr', md: 'repeat(3, 1fr)', lg: showCash ? 'repeat(5, 1fr)' : 'repeat(4, 1fr)' }, gap: 2 }}>
        <StatTile label="Orders to ship" value={stats?.awaitingFulfillment} note="Paid or cash on delivery, not shipped yet"
          component={RouterLink} to="/admin/orders?fulfillmentStatus=UNFULFILLED" />
        {showCash && (
          <StatTile label="Cash to collect" value={stats ? money(stats.cashDue) : undefined}
            note={stats ? `${stats.cashDueOrders} cash on delivery ${stats.cashDueOrders === 1 ? 'order' : 'orders'}` : undefined}
            component={RouterLink} to="/admin/orders?paymentStatus=CASH_DUE" />
        )}
        <StatTile label={inventory ? `Low stock (${inventory.lowStockThreshold} or fewer)` : 'Low stock'} value={inventory?.lowStock} note={inventory ? `${inventory.outOfStock} sold out` : undefined}
          component={RouterLink} to="/admin/products?status=low" />
        <StatTile label="Products for sale" value={inventory?.active} note={inventory ? `${inventory.products - inventory.active} hidden` : undefined}
          component={RouterLink} to="/admin/products?status=active" />
        <StatTile label="Accounts" value={users?.total} note={users ? `${users.admins} ${users.admins === 1 ? 'admin' : 'admins'}, ${users.newLast30Days} new in the last 30 days` : undefined}
          component={RouterLink} to="/admin/users" />
      </Box>
    </Box>
  );
}

function LowStock() {
  const { data: inventory } = useGetInventoryQuery();
  const rows = inventory?.lowStockItems ?? [];
  return (
    <Paper variant="outlined" sx={{ p: 2.5 }}>
      <Typography variant="h4" component="h3" sx={{ mb: 1.5 }}>Running low</Typography>
      {rows.length === 0 ? (
        <Typography sx={{ color: 'text.secondary' }}>
          {inventory ? `Every product and size has more than ${inventory.lowStockThreshold} in stock.` : ''}
        </Typography>
      ) : (
        <Table size="small">
          <TableHead><TableRow><TableCell>Product</TableCell><TableCell align="right">In stock</TableCell></TableRow></TableHead>
          <TableBody>
            {rows.map((p) => (
              <TableRow key={`${p.productId}-${p.option ?? ''}`}>
                <TableCell>
                  <Link component={RouterLink} to={`/admin/products/${p.productId}`} color="inherit" underline="hover">{p.name}</Link>
                  {p.option && <Typography component="span" variant="body2" sx={{ color: 'text.secondary' }}>, {p.option}</Typography>}
                </TableCell>
                <TableCell align="right" sx={{ fontVariantNumeric: 'tabular-nums', fontWeight: 700, color: p.stock === 0 ? 'error.main' : 'warning.main' }}>
                  {p.stock === 0 ? 'Sold out' : p.stock}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}
    </Paper>
  );
}

function RecentOrders() {
  const { data } = useGetAdminOrdersQuery({ page: 0, size: 6 });
  return (
    <Paper variant="outlined" sx={{ p: 2.5 }}>
      <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', mb: 1.5 }}>
        <Typography variant="h4" component="h3">Latest orders</Typography>
        <Button size="small" component={RouterLink} to="/admin/orders">All orders</Button>
      </Box>
      {data?.items.length === 0 ? <Typography sx={{ color: 'text.secondary' }}>No orders yet.</Typography> : (
        <Table size="small">
          <TableHead><TableRow><TableCell>Order</TableCell><TableCell>Customer</TableCell><TableCell align="right">Total</TableCell><TableCell>Status</TableCell></TableRow></TableHead>
          <TableBody>
            {data?.items.map((o) => (
              <TableRow key={o.orderId}>
                <TableCell>
                  <Link component={RouterLink} to={`/admin/orders/${o.orderId}`} sx={{ fontWeight: 700 }}>#{o.orderId}</Link>
                  <Typography variant="body2" sx={{ color: 'text.secondary' }}>{dateTime(o.createdAt)}</Typography>
                </TableCell>
                <TableCell>{o.customer}</TableCell>
                <TableCell align="right" sx={{ fontVariantNumeric: 'tabular-nums' }}>{money(o.total)}</TableCell>
                <TableCell><FulfillmentChip status={o.fulfillmentStatus} /></TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}
    </Paper>
  );
}

export default function DashboardPage() {
  return (
    <>
      <PageHeader title="Dashboard" />
      <SetupChecklist />
      <NeedsAttention />
      <Sales />
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', lg: '1fr 1fr' }, gap: 2 }}>
        <RecentOrders />
        <LowStock />
      </Box>
    </>
  );
}
