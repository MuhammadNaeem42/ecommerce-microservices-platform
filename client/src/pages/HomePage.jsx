import { useMemo } from 'react';
import { Link as RouterLink } from 'react-router';
import { useDispatch, useSelector } from 'react-redux';
import { Swiper, SwiperSlide } from 'swiper/react';
import { A11y, Autoplay, Keyboard, Navigation, Pagination } from 'swiper/modules';
import 'swiper/css';
import 'swiper/css/navigation';
import 'swiper/css/pagination';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Container from '@mui/material/Container';
import Skeleton from '@mui/material/Skeleton';
import Typography from '@mui/material/Typography';
import StorefrontOutlined from '@mui/icons-material/StorefrontOutlined';
import { useGetHomeQuery } from '../api/catalogApi';
import { useGetMyOrdersQuery } from '../api/paymentApi';
import { errorMessage } from '../api/api';
import { selectIsAdmin, selectUser } from '../app/authSlice';
import { clearRecentlyViewed, selectRecentlyViewed } from '../app/recentlyViewedSlice';
import { useRecentlyViewed, useRecommended } from '../hooks/useRecommendations';
import ProductShelf from '../components/ProductShelf';
import { imageSrc, STORE_NAME } from '../config';
import EmptyState from '../components/EmptyState';
import ProductGrid from '../components/ProductGrid';
import ProductImage from '../components/ProductImage';
import { palette } from '../theme';

const reducedMotion = typeof window !== 'undefined' && window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;

function BannerLink({ banner, children }) {
  if (!banner.linkUrl) return children;
  if (banner.linkUrl.startsWith('/')) {
    return <Box component={RouterLink} to={banner.linkUrl} sx={{ color: 'inherit', textDecoration: 'none', display: 'block' }}>{children}</Box>;
  }
  return <Box component="a" href={banner.linkUrl} sx={{ color: 'inherit', textDecoration: 'none', display: 'block' }}>{children}</Box>;
}

function Banners({ banners }) {
  return (
    <Box sx={{ '--swiper-theme-color': palette.stitch, '--swiper-navigation-size': '28px', borderBottom: 1, borderColor: 'divider' }}>
      <Swiper
        modules={[A11y, Autoplay, Keyboard, Navigation, Pagination]}
        navigation={banners.length > 1}
        pagination={banners.length > 1 ? { clickable: true } : false}
        keyboard
        loop={banners.length > 1}
        autoplay={!reducedMotion && banners.length > 1 ? { delay: 6500, pauseOnMouseEnter: true } : false}
      >
        {banners.map((b) => (
          <SwiperSlide key={b.id}>
            <BannerLink banner={b}>
              <Box
                sx={{
                  position: 'relative',
                  height: { xs: 300, md: 460 },
                  backgroundImage: `url("${imageSrc(b.imageUrl)}")`,
                  backgroundSize: 'cover',
                  backgroundPosition: 'center',
                  bgcolor: palette.ink,
                }}
                role="img"
                aria-label={b.title || 'Store banner'}
              >
                {(b.title || b.subtitle) && (
                  <Container maxWidth="xl" sx={{ position: 'relative', height: '100%', display: 'flex', alignItems: 'flex-end', pb: { xs: 5, md: 8 } }}>
                    <Box sx={{ bgcolor: '#FFFFFF', color: palette.ink, p: { xs: 2, md: 3 }, maxWidth: 520, borderLeft: `6px solid ${palette.stitch}` }}>
                      {b.title && <Typography variant="h2" component="p">{b.title}</Typography>}
                      {b.subtitle && <Typography sx={{ mt: 1, color: 'text.secondary' }}>{b.subtitle}</Typography>}
                    </Box>
                  </Container>
                )}
              </Box>
            </BannerLink>
          </SwiperSlide>
        ))}
      </Swiper>
    </Box>
  );
}

function Tiles({ title, tiles, param }) {
  if (!tiles.length) return null;
  return (
    <Box component="section" sx={{ mt: { xs: 5, md: 7 } }}>
      <Typography variant="h2" sx={{ mb: 2.5 }}>{title}</Typography>
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: 'repeat(2, 1fr)', sm: 'repeat(3, 1fr)', md: 'repeat(6, 1fr)' }, gap: 2 }}>
        {tiles.map((t) => (
          <Box key={t.id} component={RouterLink} to={`/products?${param}=${t.slug}`}
            sx={{ color: 'inherit', textDecoration: 'none', '&:hover .tile-name': { textDecoration: 'underline' } }}>
            <ProductImage src={t.imageUrl} alt="" ratio="1 / 1" sx={{ borderRadius: 1 }} />
            <Typography className="tile-name" sx={{ mt: 1, fontWeight: 700 }}>{t.name}</Typography>
          </Box>
        ))}
      </Box>
    </Box>
  );
}

function Shelf({ title, products, link }) {
  if (!products.length) return null;
  return (
    <Box component="section" sx={{ mt: { xs: 5, md: 7 } }}>
      <Box sx={{ display: 'flex', alignItems: 'baseline', justifyContent: 'space-between', mb: 2.5, gap: 2 }}>
        <Typography variant="h2">{title}</Typography>
        <Button component={RouterLink} to={link}>See all</Button>
      </Box>
      <ProductGrid products={products} />
    </Box>
  );
}

const PLACED = ['CASH_DUE', 'PAID', 'PARTIALLY_REFUNDED'];

/** "Recommended for you" from what this shopper viewed on this device and, when signed in, ordered. */
function ForYou() {
  const dispatch = useDispatch();
  const user = useSelector(selectUser);
  const viewed = useSelector(selectRecentlyViewed);
  const { data: orders } = useGetMyOrdersQuery(undefined, { skip: !user });
  const purchased = useMemo(() => [...new Set((orders ?? [])
    .filter((o) => PLACED.includes(o.paymentStatus) && o.fulfillmentStatus !== 'CANCELLED')
    .flatMap((o) => o.items.map((i) => i.productId)))], [orders]);
  // what was viewed lately steers most; past orders fill in behind it
  const seeds = useMemo(() => [...new Set([...viewed.slice(0, 10), ...purchased.slice(0, 10)])], [viewed, purchased]);
  const recommended = useRecommended(seeds, { exclude: purchased, limit: 8 });
  const recent = useRecentlyViewed({ limit: 4 });

  return (
    <>
      <ProductShelf title="Recommended for you" products={recommended.ready ? recommended.products : []}
        description={purchased.length ? 'Based on your orders and what you looked at recently.' : 'Based on what you looked at recently.'} />
      <ProductShelf title="Recently viewed" products={recent.products}
        action={<Button onClick={() => dispatch(clearRecentlyViewed())}>Clear</Button>} />
    </>
  );
}

export default function HomePage() {
  const { data, isLoading, error } = useGetHomeQuery();
  const isAdmin = useSelector(selectIsAdmin);

  if (isLoading) {
    return (
      <>
        <Skeleton variant="rectangular" sx={{ height: { xs: 300, md: 460 } }} />
        <Container maxWidth="xl" sx={{ mt: 6 }}><ProductGrid loading /></Container>
      </>
    );
  }
  if (error) {
    return <Container maxWidth="xl" sx={{ py: 6 }}><Alert severity="error">{errorMessage(error)}</Alert></Container>;
  }

  if (data.productCount === 0 && data.banners.length === 0) {
    return (
      <Container maxWidth="xl">
        <EmptyState
          icon={<StorefrontOutlined />}
          title={isAdmin ? 'Your store is empty' : `${STORE_NAME} is getting ready`}
          action={isAdmin && <Button variant="contained" size="large" component={RouterLink} to="/admin/catalog">Set up the catalog</Button>}
        >
          {isAdmin
            ? 'Add departments, categories and brands, then your first products. They appear here as soon as you save them.'
            : 'There are no products for sale yet. Check back soon.'}
        </EmptyState>
      </Container>
    );
  }

  return (
    <>
      {data.banners.length > 0 && <Banners banners={data.banners} />}
      <Container maxWidth="xl">
        {data.banners.length === 0 && (
          <Box sx={{ pt: { xs: 5, md: 8 }, maxWidth: 760 }}>
            <Typography variant="h1">{STORE_NAME}</Typography>
            <Typography sx={{ mt: 1.5, color: 'text.secondary', fontSize: '1.125rem' }}>
              Browse {data.productCount} {data.productCount === 1 ? 'product' : 'products'}, or search for something specific.
            </Typography>
          </Box>
        )}
        <Tiles title="Shop by category" tiles={data.featuredCategories} param="category" />
        <ForYou />
        <Shelf title="New in" products={data.newArrivals} link="/products?sort=newest" />
        <Shelf title="Best sellers" products={data.bestSellers} link="/products?sort=popular" />
        <Tiles title="Brands" tiles={data.featuredBrands} param="brand" />
      </Container>
    </>
  );
}
