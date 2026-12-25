import { useState } from 'react';
import { useSearchParams } from 'react-router';
import { useSelector } from 'react-redux';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import InputAdornment from '@mui/material/InputAdornment';
import Menu from '@mui/material/Menu';
import MenuItem from '@mui/material/MenuItem';
import Paper from '@mui/material/Paper';
import Table from '@mui/material/Table';
import TableBody from '@mui/material/TableBody';
import TableCell from '@mui/material/TableCell';
import TableContainer from '@mui/material/TableContainer';
import TableHead from '@mui/material/TableHead';
import TablePagination from '@mui/material/TablePagination';
import TableRow from '@mui/material/TableRow';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import SearchIcon from '@mui/icons-material/Search';
import { useGetUsersQuery, useGetUserStatsQuery, useUpdateUserMutation } from '../../api/authApi';
import { errorMessage } from '../../api/api';
import { selectUser } from '../../app/authSlice';
import { shortDate } from '../../utils/format';
import { ConfirmDialog, PageHeader, StatTile } from './common';
import { useDebounced, useToast } from './helpers';

function UserActions({ user, isSelf, onAction }) {
  const [anchor, setAnchor] = useState(null);
  const pick = (action) => { setAnchor(null); onAction(action); };
  return (
    <>
      <Button size="small" onClick={(e) => setAnchor(e.currentTarget)} aria-haspopup="true">Manage</Button>
      <Menu anchorEl={anchor} open={Boolean(anchor)} onClose={() => setAnchor(null)}>
        {user.role === 'ADMIN'
          ? <MenuItem disabled={isSelf} onClick={() => pick({ role: 'USER' })}>Remove admin access</MenuItem>
          : <MenuItem onClick={() => pick({ role: 'ADMIN' })}>Make admin</MenuItem>}
        {user.disabled
          ? <MenuItem onClick={() => pick({ disabled: false })}>Enable account</MenuItem>
          : <MenuItem disabled={isSelf} onClick={() => pick({ disabled: true })} sx={{ color: 'error.main' }}>Disable account</MenuItem>}
      </Menu>
    </>
  );
}

const CONFIRM = {
  ADMIN: (u) => ({ title: `Make ${u.username} an admin?`, body: 'Admins can change products, refund orders and manage every account, including yours.', label: 'Make admin', destructive: false }),
  USER: (u) => ({ title: `Remove admin access from ${u.username}?`, body: 'They keep their account and orders but can no longer open the admin panel.', label: 'Remove access', destructive: true }),
  disable: (u) => ({ title: `Disable ${u.username}?`, body: 'They are signed out of the store and cannot sign in again until you enable the account. Their orders are kept.', label: 'Disable account', destructive: true }),
  enable: (u) => ({ title: `Enable ${u.username}?`, body: 'They can sign in again.', label: 'Enable account', destructive: false }),
};

export default function UsersPage() {
  const me = useSelector(selectUser);
  const [params, setParams] = useSearchParams();
  const [q, setQ] = useState(params.get('q') ?? '');
  const query = useDebounced(q.trim());
  const role = params.get('role') ?? '';
  const disabledFilter = params.get('disabled') ?? '';
  const page = Number(params.get('page') ?? 0);
  const size = Number(params.get('size') ?? 25);
  const { data, isFetching, error } = useGetUsersQuery({ q: query, role, disabled: disabledFilter, page, size });
  const { data: stats } = useGetUserStatsQuery();
  const [updateUser, { isLoading: saving, error: saveError, reset }] = useUpdateUserMutation();
  const [pending, setPending] = useState(null);
  const [toast, showToast] = useToast();

  const update = (changes) => {
    const next = new URLSearchParams(params);
    Object.entries(changes).forEach(([k, v]) => (v === undefined || v === '' ? next.delete(k) : next.set(k, String(v))));
    if (!('page' in changes)) next.delete('page');
    setParams(next, { replace: true });
  };

  const ask = (user, change) => {
    reset();
    const key = change.role ?? (change.disabled ? 'disable' : 'enable');
    setPending({ user, change, ...CONFIRM[key](user) });
  };
  const apply = async () => {
    const result = await updateUser({ id: pending.user.id, body: pending.change });
    if (!result.error) {
      showToast(`${pending.user.username} updated`);
      setPending(null);
    }
  };

  return (
    <>
      <PageHeader title="Users" description="Everyone with an account. Disabling an account signs the person out of the store right away." />
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr 1fr', md: 'repeat(4, 1fr)' }, gap: 2, mb: 3 }}>
        <StatTile label="Accounts" value={stats?.total} />
        <StatTile label="New in the last 30 days" value={stats?.newLast30Days} />
        <StatTile label="Admins" value={stats?.admins} />
        <StatTile label="Disabled" value={stats?.disabled} />
      </Box>
      <Box sx={{ display: 'flex', gap: 2, mb: 2, flexWrap: 'wrap' }}>
        <TextField placeholder="Name, username or email" value={q} onChange={(e) => { setQ(e.target.value); update({ q: e.target.value }); }}
          sx={{ flex: 1, minWidth: 220, maxWidth: 360 }}
          slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchIcon fontSize="small" /></InputAdornment> } }} />
        <TextField select label="Role" value={role} onChange={(e) => update({ role: e.target.value })} sx={{ width: 160 }}>
          <MenuItem value="">Any</MenuItem>
          <MenuItem value="USER">Customer</MenuItem>
          <MenuItem value="ADMIN">Admin</MenuItem>
        </TextField>
        <TextField select label="Account" value={disabledFilter} onChange={(e) => update({ disabled: e.target.value })} sx={{ width: 160 }}>
          <MenuItem value="">Any</MenuItem>
          <MenuItem value="false">Active</MenuItem>
          <MenuItem value="true">Disabled</MenuItem>
        </TextField>
      </Box>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{errorMessage(error)}</Alert>}
      <Paper variant="outlined" sx={{ opacity: isFetching ? 0.7 : 1 }}>
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Name</TableCell>
                <TableCell>Email</TableCell>
                <TableCell>Role</TableCell>
                <TableCell>Sign-in</TableCell>
                <TableCell>Joined</TableCell>
                <TableCell>Last sign-in</TableCell>
                <TableCell align="right" />
              </TableRow>
            </TableHead>
            <TableBody>
              {data?.items.map((u) => (
                <TableRow key={u.id} sx={{ opacity: u.disabled ? 0.6 : 1 }}>
                  <TableCell>
                    <Typography variant="body2" sx={{ fontWeight: 600 }}>{u.firstName} {u.lastName}{u.id === me?.id ? ' (you)' : ''}</Typography>
                    <Typography variant="body2" sx={{ color: 'text.secondary' }}>{u.username}</Typography>
                  </TableCell>
                  <TableCell>{u.email}</TableCell>
                  <TableCell>{u.role === 'ADMIN' ? <strong>Admin</strong> : 'Customer'}{u.disabled && <Typography variant="body2" sx={{ color: 'error.main' }}>Disabled</Typography>}</TableCell>
                  <TableCell>{u.googleAccount ? 'Google' : 'Password'}</TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>{shortDate(u.createdAt)}</TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>{u.lastLoginAt ? shortDate(u.lastLoginAt) : 'Never'}</TableCell>
                  <TableCell align="right"><UserActions user={u} isSelf={u.id === me?.id} onAction={(change) => ask(u, change)} /></TableCell>
                </TableRow>
              ))}
              {data?.items.length === 0 && (
                <TableRow><TableCell colSpan={7} sx={{ py: 4, textAlign: 'center', color: 'text.secondary' }}>No accounts match.</TableCell></TableRow>
              )}
            </TableBody>
          </Table>
        </TableContainer>
        <TablePagination component="div" count={data?.total ?? 0} page={page} rowsPerPage={size} rowsPerPageOptions={[25, 50, 100]}
          onPageChange={(_e, p) => update({ page: p || undefined })} onRowsPerPageChange={(e) => update({ size: e.target.value })} />
      </Paper>
      <ConfirmDialog open={Boolean(pending)} title={pending?.title} confirmLabel={pending?.label} destructive={pending?.destructive}
        busy={saving} onConfirm={apply} onClose={() => setPending(null)}>
        {pending?.body}
        {saveError && <Alert severity="error" sx={{ mt: 2 }}>{errorMessage(saveError)}</Alert>}
      </ConfirmDialog>
      {toast}
    </>
  );
}
