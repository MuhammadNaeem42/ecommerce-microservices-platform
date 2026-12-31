import { Navigate, Outlet } from 'react-router';
import { useSelector } from 'react-redux';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Skeleton from '@mui/material/Skeleton';
import AccountBalanceWalletOutlined from '@mui/icons-material/AccountBalanceWalletOutlined';
import Inventory2Outlined from '@mui/icons-material/Inventory2Outlined';
import InsightsOutlined from '@mui/icons-material/InsightsOutlined';
import LocalShippingOutlined from '@mui/icons-material/LocalShippingOutlined';
import OpenInNew from '@mui/icons-material/OpenInNew';
import PeopleOutlined from '@mui/icons-material/PeopleOutlined';
import SettingsOutlined from '@mui/icons-material/SettingsOutlined';
import { errorMessage } from '../../api/api';
import { useGetMyShopQuery, useGetSellerOrderCountsQuery } from '../../api/sellerApi';
import { selectUser } from '../../app/authSlice';
import PanelLayout from '../../components/layout/PanelLayout';
import { STORE_NAME } from '../../config';

const NAV = [
  { to: '/seller', label: 'Dashboard', icon: <InsightsOutlined />, end: true },
  { to: '/seller/orders', label: 'Orders', icon: <LocalShippingOutlined /> },
  { to: '/seller/customers', label: 'Customers', icon: <PeopleOutlined /> },
  { to: '/seller/finance', label: 'Finance', icon: <AccountBalanceWalletOutlined /> },
  { to: '/seller/products', label: 'Products', icon: <Inventory2Outlined /> },
  { to: '/seller/shop', label: 'Shop settings', icon: <SettingsOutlined /> },
];

/**
 * A seller's own back office, for shops the store has approved (and suspended ones, which can look but not
 * change). Anyone else is sent to apply. The pages get the shop through the outlet context.
 */
export default function SellerLayout() {
  const user = useSelector(selectUser);
  const { data: shop, error, isLoading } = useGetMyShopQuery();
  const ready = shop?.status === 'APPROVED' || shop?.status === 'SUSPENDED';
  // new orders waiting for the seller to accept them, shown beside Orders
  const { data: counts } = useGetSellerOrderCountsQuery(undefined, { skip: !ready, pollingInterval: 60000 });
  if (isLoading) return <Box sx={{ p: 4 }}><Skeleton variant="rectangular" height={420} /></Box>;
  if (error?.status === 404 || shop?.status === 'PENDING' || shop?.status === 'REJECTED') return <Navigate to="/sell" replace />;
  if (error) return <Box sx={{ p: 4 }}><Alert severity="error">{errorMessage(error)}</Alert></Box>;
  const links = shop.status === 'APPROVED' ? [{ to: `/shops/${shop.slug}`, label: 'Your shop page', icon: <OpenInNew /> }] : [];
  return (
    <PanelLayout title={shop.name} caption={`Seller on ${STORE_NAME}`} label="Seller" links={links}
      nav={NAV.map((item) => (item.to === '/seller/orders' ? { ...item, badge: counts?.newOrders } : item))}
      footer={user?.email ?? user?.username}>
      <Outlet context={shop} />
    </PanelLayout>
  );
}
