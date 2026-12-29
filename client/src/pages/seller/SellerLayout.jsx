import { Navigate, Outlet } from 'react-router';
import { useSelector } from 'react-redux';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Skeleton from '@mui/material/Skeleton';
import CheckroomOutlined from '@mui/icons-material/CheckroomOutlined';
import InsightsOutlined from '@mui/icons-material/InsightsOutlined';
import OpenInNew from '@mui/icons-material/OpenInNew';
import SettingsOutlined from '@mui/icons-material/SettingsOutlined';
import { errorMessage } from '../../api/api';
import { useGetMyShopQuery } from '../../api/sellerApi';
import { selectUser } from '../../app/authSlice';
import PanelLayout from '../../components/layout/PanelLayout';
import { STORE_NAME } from '../../config';

const NAV = [
  { to: '/seller', label: 'Dashboard', icon: <InsightsOutlined />, end: true },
  { to: '/seller/products', label: 'Products', icon: <CheckroomOutlined /> },
  { to: '/seller/shop', label: 'Shop settings', icon: <SettingsOutlined /> },
];

/**
 * A seller's own back office, for shops the store has approved (and suspended ones, which can look but not
 * change). Anyone else is sent to apply. The pages get the shop through the outlet context.
 */
export default function SellerLayout() {
  const user = useSelector(selectUser);
  const { data: shop, error, isLoading } = useGetMyShopQuery();
  if (isLoading) return <Box sx={{ p: 4 }}><Skeleton variant="rectangular" height={420} /></Box>;
  if (error?.status === 404 || shop?.status === 'PENDING' || shop?.status === 'REJECTED') return <Navigate to="/sell" replace />;
  if (error) return <Box sx={{ p: 4 }}><Alert severity="error">{errorMessage(error)}</Alert></Box>;
  const links = shop.status === 'APPROVED' ? [{ to: `/shops/${shop.slug}`, label: 'Your shop page', icon: <OpenInNew /> }] : [];
  return (
    <PanelLayout title={shop.name} caption={`Seller on ${STORE_NAME}`} label="Seller" nav={NAV} links={links}
      footer={user?.email ?? user?.username}>
      <Outlet context={shop} />
    </PanelLayout>
  );
}
