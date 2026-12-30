import { createBrowserRouter } from 'react-router';
import StoreLayout from './components/layout/StoreLayout';
import RouteError from './components/RouteError';
import { RequireAdmin, RequireAuth } from './components/RequireAuth';
import HomePage from './pages/HomePage';
import ProductListPage from './pages/ProductListPage';
import ProductPage from './pages/ProductPage';
import BagPage from './pages/BagPage';
import NotFoundPage from './pages/NotFoundPage';
import { ForgotPasswordPage, ResetPasswordPage, SignInPage, SignUpPage } from './pages/AuthPages';

// Checkout (Stripe) and the admin panel load on demand so shoppers download less.
const lazyPage = (load, name = 'default') => async () => ({ Component: (await load())[name] });

export const router = createBrowserRouter([
  {
    element: <StoreLayout />,
    errorElement: <RouteError />,
    children: [
      {
        errorElement: <RouteError />,
        children: [
          { index: true, element: <HomePage /> },
          { path: 'products', element: <ProductListPage /> },
          { path: 'products/:id', element: <ProductPage /> },
          { path: 'bag', element: <BagPage /> },
          { path: 'checkout', lazy: lazyPage(() => import('./pages/CheckoutPage')) },
          { path: 'order-confirmation', lazy: lazyPage(() => import('./pages/OrderConfirmationPage')) },
          { path: 'signin', element: <SignInPage /> },
          { path: 'signup', element: <SignUpPage /> },
          { path: 'forgot-password', element: <ForgotPasswordPage /> },
          { path: 'reset-password', element: <ResetPasswordPage /> },
          { path: 'track-order', lazy: lazyPage(() => import('./pages/TrackOrderPage')) },
          { path: 'shops/:slug', lazy: lazyPage(() => import('./pages/ShopPage')) },
          { path: 'sell', lazy: lazyPage(() => import('./pages/seller/SellPage')) },
          {
            element: <RequireAuth />,
            children: [
              { path: 'orders', lazy: lazyPage(() => import('./pages/OrdersPage')) },
              { path: 'orders/:id', lazy: lazyPage(() => import('./pages/OrdersPage'), 'OrderDetailPage') },
              { path: 'saved', lazy: lazyPage(() => import('./pages/SavedPage')) },
              { path: 'account', lazy: lazyPage(() => import('./pages/AccountPage')) },
            ],
          },
          { path: '*', element: <NotFoundPage /> },
        ],
      },
    ],
  },
  {
    // each marketplace seller's own panel (their shop must be approved)
    path: 'seller',
    element: <RequireAuth />,
    errorElement: <RouteError />,
    children: [
      {
        lazy: lazyPage(() => import('./pages/seller/SellerLayout')),
        children: [
          { index: true, lazy: lazyPage(() => import('./pages/seller/SellerPages'), 'SellerHomePage') },
          { path: 'products', lazy: lazyPage(() => import('./pages/seller/SellerPages'), 'SellerProductsPage') },
          { path: 'products/new', lazy: lazyPage(() => import('./pages/seller/SellerProductFormPage')) },
          { path: 'products/:id', lazy: lazyPage(() => import('./pages/seller/SellerProductFormPage')) },
          { path: 'shop', lazy: lazyPage(() => import('./pages/seller/SellerPages'), 'SellerShopPage') },
          { path: 'orders', lazy: lazyPage(() => import('./pages/seller/SellerOrderPages'), 'SellerOrdersPage') },
          { path: 'orders/:id', lazy: lazyPage(() => import('./pages/seller/SellerOrderPages'), 'SellerOrderPage') },
          { path: 'customers', lazy: lazyPage(() => import('./pages/seller/SellerOrderPages'), 'SellerCustomersPage') },
          { path: 'finance', lazy: lazyPage(() => import('./pages/seller/SellerFinancePage')) },
        ],
      },
      // printed on its own, without the panel around it
      { path: 'orders/:id/label', lazy: lazyPage(() => import('./pages/seller/ShippingLabel')) },
    ],
  },
  {
    path: 'admin',
    element: <RequireAdmin />,
    errorElement: <RouteError />,
    children: [
      {
        lazy: lazyPage(() => import('./pages/admin/AdminLayout')),
        children: [
          { index: true, lazy: lazyPage(() => import('./pages/admin/DashboardPage')) },
          { path: 'products', lazy: lazyPage(() => import('./pages/admin/ProductsPage')) },
          { path: 'products/new', lazy: lazyPage(() => import('./pages/admin/ProductFormPage')) },
          { path: 'products/:id', lazy: lazyPage(() => import('./pages/admin/ProductFormPage')) },
          { path: 'sellers', lazy: lazyPage(() => import('./pages/admin/SellersPage')) },
          { path: 'sellers/:id', lazy: lazyPage(() => import('./pages/admin/SellersPage'), 'SellerDetailPage') },
          { path: 'catalog', lazy: lazyPage(() => import('./pages/admin/CatalogSetupPage')) },
          { path: 'homepage', lazy: lazyPage(() => import('./pages/admin/BannersPage')) },
          { path: 'orders', lazy: lazyPage(() => import('./pages/admin/OrdersPage')) },
          { path: 'orders/:id', lazy: lazyPage(() => import('./pages/admin/OrderDetailPage')) },
          { path: 'users', lazy: lazyPage(() => import('./pages/admin/UsersPage')) },
          { path: 'reviews', lazy: lazyPage(() => import('./pages/admin/ReviewsPage')) },
          { path: 'discounts', lazy: lazyPage(() => import('./pages/admin/DiscountsPage')) },
          { path: 'returns', lazy: lazyPage(() => import('./pages/admin/ReturnsPage')) },
          { path: 'returns/:id', lazy: lazyPage(() => import('./pages/admin/ReturnsPage'), 'ReturnDetailPage') },
          { path: 'emails', lazy: lazyPage(() => import('./pages/admin/EmailsPage')) },
          { path: 'finance', lazy: lazyPage(() => import('./pages/admin/FinancePages'), 'AdminFinancePage') },
          { path: 'finance/payouts/:id', lazy: lazyPage(() => import('./pages/admin/FinancePages'), 'AdminPayoutPage') },
          { path: 'finance/sellers/:id', lazy: lazyPage(() => import('./pages/admin/FinancePages'), 'AdminSellerFinancePage') },
          { path: 'finance/commission', lazy: lazyPage(() => import('./pages/admin/FinancePages'), 'AdminCommissionPage') },
        ],
      },
    ],
  },
]);
