import { useState } from 'react';
import { Link as RouterLink, NavLink, useNavigate } from 'react-router';
import { useDispatch, useSelector } from 'react-redux';
import AppBar from '@mui/material/AppBar';
import Badge from '@mui/material/Badge';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Container from '@mui/material/Container';
import Divider from '@mui/material/Divider';
import Drawer from '@mui/material/Drawer';
import IconButton from '@mui/material/IconButton';
import List from '@mui/material/List';
import ListItemButton from '@mui/material/ListItemButton';
import ListItemText from '@mui/material/ListItemText';
import ListSubheader from '@mui/material/ListSubheader';
import Menu from '@mui/material/Menu';
import MenuItem from '@mui/material/MenuItem';
import Popover from '@mui/material/Popover';
import Toolbar from '@mui/material/Toolbar';
import Typography from '@mui/material/Typography';
import FavoriteBorder from '@mui/icons-material/FavoriteBorder';
import MenuIcon from '@mui/icons-material/Menu';
import PersonOutlined from '@mui/icons-material/PersonOutlined';
import ShoppingBagOutlined from '@mui/icons-material/ShoppingBagOutlined';
import { useGetNavigationQuery } from '../../api/catalogApi';
import { api } from '../../api/api';
import { useGetMyShopQuery } from '../../api/sellerApi';
import { selectIsAdmin, selectUser, signedOut } from '../../app/authSlice';
import { selectBagCount } from '../../app/bagSlice';
import { STORE_NAME } from '../../config';
import { palette } from '../../theme';
import SearchBox from './SearchBox';

export function Logo() {
  return (
    <Typography
      component={RouterLink}
      to="/"
      variant="h4"
      sx={{
        color: 'primary.main',
        textDecoration: 'none',
        whiteSpace: 'nowrap',
        borderBottom: `2px dashed ${palette.stitch}`,
        pb: 0.25,
        '&:focus-visible': { outline: `2px solid ${palette.ink}`, outlineOffset: 4 },
      }}
    >
      {STORE_NAME}
    </Typography>
  );
}

function DepartmentLink({ department }) {
  const [anchor, setAnchor] = useState(null);
  const hasLinks = department.categories.length > 0 || department.brands.length > 0;
  return (
    <>
      <Button
        color="inherit"
        onClick={(e) => setAnchor(e.currentTarget)}
        aria-haspopup="true"
        aria-expanded={Boolean(anchor)}
        sx={{ px: 1.5, fontWeight: 600, borderRadius: 1 }}
      >
        {department.name}
      </Button>
      <Popover
        open={Boolean(anchor)}
        anchorEl={anchor}
        onClose={() => setAnchor(null)}
        anchorOrigin={{ vertical: 'bottom', horizontal: 'left' }}
        slotProps={{ paper: { variant: 'outlined', sx: { mt: 0.5, p: 2.5, minWidth: 320 } } }}
      >
        <Box sx={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 3 }} onClick={() => setAnchor(null)}>
          <Box>
            <Typography variant="h6" sx={{ mb: 1 }}>Categories</Typography>
            {department.categories.map((c) => (
              <MenuLink key={c.slug} to={`/products?department=${department.slug}&category=${c.slug}`}>{c.name}</MenuLink>
            ))}
            <MenuLink to={`/products?department=${department.slug}`} strong>All {department.name}</MenuLink>
          </Box>
          <Box>
            <Typography variant="h6" sx={{ mb: 1 }}>Brands</Typography>
            {department.brands.map((b) => (
              <MenuLink key={b.slug} to={`/products?department=${department.slug}&brand=${b.slug}`}>{b.name}</MenuLink>
            ))}
            {!hasLinks && <Typography variant="body2" sx={{ color: 'text.secondary' }}>Nothing here yet.</Typography>}
          </Box>
        </Box>
      </Popover>
    </>
  );
}

function MenuLink({ to, children, strong }) {
  return (
    <Typography
      component={RouterLink}
      to={to}
      variant="body2"
      sx={{ display: 'block', py: 0.5, color: 'text.primary', textDecoration: 'none', fontWeight: strong ? 700 : 500,
        '&:hover': { textDecoration: 'underline' } }}
    >
      {children}
    </Typography>
  );
}

/** "Seller panel" for people with a shop, otherwise the way to open one. Asks only once the menu is open. */
function SellerMenuItem({ onClick }) {
  const { data: shop } = useGetMyShopQuery();
  const panel = shop?.status === 'APPROVED' || shop?.status === 'SUSPENDED';
  const applied = shop?.status === 'PENDING' || shop?.status === 'REJECTED';
  return (
    <MenuItem component={RouterLink} to={panel ? '/seller' : '/sell'} onClick={onClick}>
      {panel ? 'Seller panel' : applied ? 'Your shop application' : `Sell on ${STORE_NAME}`}
    </MenuItem>
  );
}

function AccountMenu() {
  const user = useSelector(selectUser);
  const isAdmin = useSelector(selectIsAdmin);
  const dispatch = useDispatch();
  const navigate = useNavigate();
  const [anchor, setAnchor] = useState(null);

  if (!user) {
    return (
      <Button component={RouterLink} to="/signin" color="inherit" startIcon={<PersonOutlined />} sx={{ whiteSpace: 'nowrap' }}>
        Sign in
      </Button>
    );
  }
  const signOut = () => {
    setAnchor(null);
    window.google?.accounts?.id?.disableAutoSelect?.();
    dispatch(signedOut());
    dispatch(api.util.resetApiState());
    navigate('/');
  };
  return (
    <>
      <Button color="inherit" startIcon={<PersonOutlined />} onClick={(e) => setAnchor(e.currentTarget)} sx={{ whiteSpace: 'nowrap' }}>
        {user.firstName || user.username}
      </Button>
      <Menu anchorEl={anchor} open={Boolean(anchor)} onClose={() => setAnchor(null)}>
        <MenuItem component={RouterLink} to="/account" onClick={() => setAnchor(null)}>My account</MenuItem>
        <MenuItem component={RouterLink} to="/orders" onClick={() => setAnchor(null)}>My orders</MenuItem>
        <MenuItem component={RouterLink} to="/saved" onClick={() => setAnchor(null)}>Saved items</MenuItem>
        <SellerMenuItem onClick={() => setAnchor(null)} />
        {isAdmin && <MenuItem component={RouterLink} to="/admin" onClick={() => setAnchor(null)}>Admin panel</MenuItem>}
        <Divider />
        <MenuItem onClick={signOut}>Sign out</MenuItem>
      </Menu>
    </>
  );
}

function MobileNav({ open, onClose, departments }) {
  return (
    <Drawer open={open} onClose={onClose}>
      <Box sx={{ width: 300, p: 2 }}>
        <Box sx={{ mb: 2 }}><SearchBox onDone={onClose} /></Box>
        <List dense>
          {departments.map((d) => (
            <Box key={d.slug} sx={{ mb: 1 }}>
              <ListSubheader disableSticky sx={{ px: 1, fontWeight: 700, color: 'text.primary', fontSize: '1rem' }}>{d.name}</ListSubheader>
              <ListItemButton component={RouterLink} to={`/products?department=${d.slug}`} onClick={onClose}>
                <ListItemText primary={`All ${d.name}`} />
              </ListItemButton>
              {d.categories.map((c) => (
                <ListItemButton key={c.slug} component={RouterLink} to={`/products?department=${d.slug}&category=${c.slug}`} onClick={onClose}>
                  <ListItemText primary={c.name} />
                </ListItemButton>
              ))}
            </Box>
          ))}
        </List>
      </Box>
    </Drawer>
  );
}

export default function Header() {
  const { data: departments = [] } = useGetNavigationQuery();
  const count = useSelector(selectBagCount);
  const [mobileOpen, setMobileOpen] = useState(false);

  return (
    <AppBar position="sticky" sx={{ bgcolor: 'background.paper' }}>
      <Container maxWidth="xl">
        <Toolbar disableGutters sx={{ gap: { xs: 1, md: 3 }, minHeight: { xs: 60, md: 72 } }}>
          <IconButton edge="start" onClick={() => setMobileOpen(true)} sx={{ display: { md: 'none' } }} aria-label="Open menu">
            <MenuIcon />
          </IconButton>
          <Logo />
          <Box sx={{ flex: 1, maxWidth: 560, mx: 'auto', display: { xs: 'none', md: 'block' } }}>
            <SearchBox />
          </Box>
          <Box sx={{ ml: 'auto', display: 'flex', alignItems: 'center', gap: 0.5 }}>
            <AccountMenu />
            <IconButton component={NavLink} to="/saved" aria-label="Saved items" color="inherit">
              <FavoriteBorder />
            </IconButton>
            <IconButton component={NavLink} to="/bag" aria-label={`Shopping bag, ${count} items`} color="inherit">
              <Badge badgeContent={count} color="secondary" max={99}>
                <ShoppingBagOutlined />
              </Badge>
            </IconButton>
          </Box>
        </Toolbar>
        {departments.length > 0 && (
          <Box component="nav" aria-label="Departments" sx={{ display: { xs: 'none', md: 'flex' }, gap: 0.5, pb: 1, ml: -1.5 }}>
            {departments.map((d) => <DepartmentLink key={d.slug} department={d} />)}
          </Box>
        )}
      </Container>
      <MobileNav open={mobileOpen} onClose={() => setMobileOpen(false)} departments={departments} />
    </AppBar>
  );
}
