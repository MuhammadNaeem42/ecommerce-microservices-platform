import { useCallback } from 'react';
import { Link as RouterLink, Navigate, useLocation, useNavigate } from 'react-router';
import { useSelector } from 'react-redux';
import { Controller, useForm } from 'react-hook-form';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Container from '@mui/material/Container';
import Divider from '@mui/material/Divider';
import Link from '@mui/material/Link';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import { useGetAuthConfigQuery, useLoginMutation, useSignupMutation } from '../api/authApi';
import { errorMessage, fieldErrors } from '../api/api';
import { selectUser } from '../app/authSlice';
import GoogleButton from '../components/GoogleButton';

function useAfterSignIn() {
  const navigate = useNavigate();
  const location = useLocation();
  const from = location.state?.from;
  // Only same-site paths: never redirect to another origin after sign-in.
  const to = typeof from === 'string' && from.startsWith('/') && !from.startsWith('//') ? from : '/';
  return { to, done: useCallback(() => navigate(to, { replace: true }), [navigate, to]) };
}

function AuthShell({ title, children, footer }) {
  const { data: config } = useGetAuthConfigQuery();
  const { done } = useAfterSignIn();
  return (
    <Container maxWidth="xs" sx={{ py: { xs: 5, md: 8 } }}>
      <Typography variant="h1" sx={{ fontSize: '2.25rem', mb: 3 }}>{title}</Typography>
      {config?.googleClientId && (
        <>
          <GoogleButton onSignedIn={done} />
          <Divider sx={{ my: 3, color: 'text.secondary', fontSize: '0.875rem' }}>or</Divider>
        </>
      )}
      {children}
      <Typography sx={{ mt: 3, color: 'text.secondary' }}>{footer}</Typography>
    </Container>
  );
}

function Field({ control, name, rules, serverErrors, ...props }) {
  return (
    <Controller name={name} control={control} rules={rules}
      render={({ field, fieldState }) => (
        <TextField {...field} {...props} fullWidth
          error={Boolean(fieldState.error || serverErrors[name])}
          helperText={fieldState.error?.message ?? serverErrors[name]} />
      )} />
  );
}

export function SignInPage() {
  const user = useSelector(selectUser);
  const { to, done } = useAfterSignIn();
  const location = useLocation();
  const [login, { error, isLoading }] = useLoginMutation();
  const { control, handleSubmit } = useForm({ defaultValues: { login: '', password: '' } });
  if (user) return <Navigate to={to} replace />;

  const onSubmit = async (values) => {
    const result = await login(values);
    if (!result.error) done();
  };
  return (
    <AuthShell title="Sign in" footer={<>New here? <Link component={RouterLink} to="/signup" state={location.state}>Create an account</Link></>}>
      <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)} sx={{ display: 'grid', gap: 2 }}>
        {error && <Alert severity="error">{errorMessage(error)}</Alert>}
        <Field control={control} name="login" label="Username or email" autoComplete="username" autoFocus
          rules={{ required: 'Enter your username or email' }} serverErrors={fieldErrors(error)} />
        <Field control={control} name="password" label="Password" type="password" autoComplete="current-password"
          rules={{ required: 'Enter your password' }} serverErrors={fieldErrors(error)} />
        <Button type="submit" variant="contained" size="large" disabled={isLoading}>{isLoading ? 'Signing in…' : 'Sign in'}</Button>
      </Box>
    </AuthShell>
  );
}

export function SignUpPage() {
  const user = useSelector(selectUser);
  const { to, done } = useAfterSignIn();
  const location = useLocation();
  const [signup, { error, isLoading }] = useSignupMutation();
  const { control, handleSubmit } = useForm({
    defaultValues: { firstName: '', lastName: '', username: '', email: '', password: '' },
  });
  if (user) return <Navigate to={to} replace />;
  const server = fieldErrors(error);
  const onSubmit = async (values) => {
    const result = await signup(values);
    if (!result.error) done();
  };
  return (
    <AuthShell title="Create an account" footer={<>Already have an account? <Link component={RouterLink} to="/signin" state={location.state}>Sign in</Link></>}>
      <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)} sx={{ display: 'grid', gap: 2 }}>
        {error && error.status !== 400 && <Alert severity="error">{errorMessage(error)}</Alert>}
        <Box sx={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 2 }}>
          <Field control={control} name="firstName" label="First name" autoComplete="given-name"
            rules={{ required: 'First name is required' }} serverErrors={server} />
          <Field control={control} name="lastName" label="Last name" autoComplete="family-name"
            rules={{ required: 'Last name is required' }} serverErrors={server} />
        </Box>
        <Field control={control} name="username" label="Username" autoComplete="username"
          rules={{ required: 'Username is required', pattern: { value: /^[A-Za-z0-9._-]{3,50}$/, message: "3-50 characters: letters, digits, '.', '_' or '-'" } }}
          serverErrors={server} />
        <Field control={control} name="email" label="Email" type="email" autoComplete="email"
          rules={{ required: 'Email is required', pattern: { value: /^[^\s@]+@[^\s@]+\.[^\s@]+$/, message: 'Enter a valid email address' } }}
          serverErrors={server} />
        <Field control={control} name="password" label="Password" type="password" autoComplete="new-password"
          rules={{ required: 'Password is required', minLength: { value: 8, message: 'At least 8 characters' } }}
          serverErrors={server} />
        <Button type="submit" variant="contained" size="large" disabled={isLoading}>{isLoading ? 'Creating account…' : 'Create account'}</Button>
      </Box>
    </AuthShell>
  );
}
