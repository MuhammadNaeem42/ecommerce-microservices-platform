import { Outlet } from 'react-router';
import { useSelector } from 'react-redux';
import InsightsOutlined from '@mui/icons-material/InsightsOutlined';
import Inventory2Outlined from '@mui/icons-material/Inventory2Outlined';
import CategoryOutlined from '@mui/icons-material/CategoryOutlined';
import ViewCarouselOutlined from '@mui/icons-material/ViewCarouselOutlined';
import ReceiptLongOutlined from '@mui/icons-material/ReceiptLongOutlined';
import AccountBalanceWalletOutlined from '@mui/icons-material/AccountBalanceWalletOutlined';
import AssignmentReturnOutlined from '@mui/icons-material/AssignmentReturnOutlined';
import PeopleOutlined from '@mui/icons-material/PeopleOutlined';
import RateReviewOutlined from '@mui/icons-material/RateReviewOutlined';
import SellOutlined from '@mui/icons-material/SellOutlined';
import MailOutlined from '@mui/icons-material/MailOutlined';
import StoreMallDirectoryOutlined from '@mui/icons-material/StoreMallDirectoryOutlined';
import { useGetPayoutCountsQuery } from '../../api/financeApi';
import { useGetAdminSellerCountsQuery } from '../../api/sellerApi';
import { selectUser } from '../../app/authSlice';
import PanelLayout from '../../components/layout/PanelLayout';
import { STORE_NAME } from '../../config';

const NAV = [
  { to: '/admin', label: 'Dashboard', icon: <InsightsOutlined />, end: true },
  { to: '/admin/orders', label: 'Orders', icon: <ReceiptLongOutlined /> },
  { to: '/admin/returns', label: 'Returns', icon: <AssignmentReturnOutlined /> },
  { to: '/admin/products', label: 'Products', icon: <Inventory2Outlined /> },
  { to: '/admin/sellers', label: 'Sellers', icon: <StoreMallDirectoryOutlined /> },
  { to: '/admin/finance', label: 'Finance', icon: <AccountBalanceWalletOutlined /> },
  { to: '/admin/catalog', label: 'Catalog setup', icon: <CategoryOutlined /> },
  { to: '/admin/homepage', label: 'Homepage', icon: <ViewCarouselOutlined /> },
  { to: '/admin/discounts', label: 'Discount codes', icon: <SellOutlined /> },
  { to: '/admin/reviews', label: 'Reviews', icon: <RateReviewOutlined /> },
  { to: '/admin/users', label: 'Users', icon: <PeopleOutlined /> },
  { to: '/admin/emails', label: 'Emails', icon: <MailOutlined /> },
];

export default function AdminLayout() {
  const user = useSelector(selectUser);
  // shop applications waiting for a decision, shown beside "Sellers"
  const { data: sellerCounts } = useGetAdminSellerCountsQuery(undefined, { pollingInterval: 120000 });
  // shops' payout requests waiting to be paid, shown beside "Finance"
  const { data: payoutCounts } = useGetPayoutCountsQuery(undefined, { pollingInterval: 120000 });
  const badges = { '/admin/sellers': sellerCounts?.pending, '/admin/finance': payoutCounts?.requested };
  const nav = NAV.map((item) => (item.to in badges ? { ...item, badge: badges[item.to] } : item));
  return (
    <PanelLayout title={STORE_NAME} caption="Admin" label="Admin" nav={nav} footer={user?.email} mobileTitle={`${STORE_NAME} admin`}>
      <Outlet />
    </PanelLayout>
  );
}
