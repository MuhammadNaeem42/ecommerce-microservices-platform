import { useCallback, useEffect, useState } from 'react';
import { Link as RouterLink, Navigate, useLocation, useNavigate, useSearchParams } from 'react-router';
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
import {
  useForgotPasswordMutation, useGetAuthConfigQuery, useLoginMutation, useResetPasswordMutation, useSignupMutation,
} from '../api/authApi';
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

function AuthShell({ title, intro, children, footer, google = true }) {
  const { data: config } = useGetAuthConfigQuery(undefined, { skip: !google });
  const { done } = useAfterSignIn();
  return (
    <Container maxWidth="xs" sx={{ py: { xs: 5, md: 8 } }}>
      <Typography variant="h1" sx={{ fontSize: '2.25rem', mb: intro ? 1.5 : 3 }}>{title}</Typography>
      {intro && <Typography sx={{ color: 'text.secondary', mb: 3 }}>{intro}</Typography>}
      {google && config?.googleClientId && (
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
        <Link component={RouterLink} to="/forgot-password" sx={{ justifySelf: 'end', mt: -1 }}>Forgot password?</Link>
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

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export function ForgotPasswordPage() {
  const [forgot, { data, error, isLoading }] = useForgotPasswordMutation();
  const [sentTo, setSentTo] = useState('');
  const { control, handleSubmit } = useForm({ defaultValues: { email: '' } });
  const onSubmit = async ({ email }) => {
    const result = await forgot(email.trim());
    if (!result.error) setSentTo(email.trim());
  };
  const footer = <>Remembered it? <Link component={RouterLink} to="/signin">Sign in</Link></>;

  if (sentTo && data) {
    return (
      <AuthShell title="Check your email" google={false} footer={footer}>
        <Typography sx={{ mb: 2 }}>{data.message}</Typography>
        <Typography sx={{ color: 'text.secondary' }}>
          We sent it to <strong>{sentTo}</strong> if that address has an account. The link works for 30 minutes.
          Nothing there? Check your spam folder, or ask again in a minute.
        </Typography>
        <Button sx={{ mt: 3, px: 0 }} onClick={() => setSentTo('')}>Use a different email</Button>
      </AuthShell>
    );
  }
  return (
    <AuthShell title="Forgot your password?" google={false} footer={footer}
      intro="Enter the email on your account and we'll send you a link to choose a new password.">
      <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)} sx={{ display: 'grid', gap: 2 }}>
        {error && <Alert severity="error">{error.status === 429 ? 'Too many tries. Wait a minute, then try again.' : errorMessage(error)}</Alert>}
        <Field control={control} name="email" label="Email" type="email" autoComplete="email" autoFocus
          rules={{ required: 'Enter your email', pattern: { value: EMAIL, message: 'Enter a valid email address' } }}
          serverErrors={fieldErrors(error)} />
        <Button type="submit" variant="contained" size="large" disabled={isLoading}>{isLoading ? 'Sending…' : 'Send reset link'}</Button>
      </Box>
    </AuthShell>
  );
}

export function ResetPasswordPage() {
  const [params, setParams] = useSearchParams();
  const navigate = useNavigate();
  // keep the secret out of the address bar (and browser history) once it has been read
  const [token] = useState(() => params.get('token') ?? '');
  useEffect(() => {
    if (params.has('token')) setParams({}, { replace: true });
  }, [params, setParams]);
  const [reset, { error, isLoading }] = useResetPasswordMutation();
  const { control, handleSubmit, getValues } = useForm({ defaultValues: { password: '', confirm: '' } });
  const footer = <>Remembered it? <Link component={RouterLink} to="/signin">Sign in</Link></>;

  if (!token) {
    return (
      <AuthShell title="Reset link incomplete" google={false} footer={footer}>
        <Typography sx={{ mb: 3 }}>Open the link from the email again, or ask for a new one.</Typography>
        <Button variant="contained" component={RouterLink} to="/forgot-password">Ask for a new link</Button>
      </AuthShell>
    );
  }
  const onSubmit = async ({ password }) => {
    const result = await reset({ token, password });
    if (!result.error) navigate('/', { replace: true, state: { notice: 'Your password was changed. You are signed in.' } });
  };
  const server = fieldErrors(error);
  return (
    <AuthShell title="Choose a new password" google={false} footer={footer}>
      <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)} sx={{ display: 'grid', gap: 2 }}>
        {error && error.status !== 400 && <Alert severity="error">{errorMessage(error)}</Alert>}
        {error?.status === 400 && !server.password && (
          <Alert severity="error" action={<Button color="inherit" size="small" component={RouterLink} to="/forgot-password">New link</Button>}>
            {errorMessage(error)}
          </Alert>
        )}
        <Field control={control} name="password" label="New password" type="password" autoComplete="new-password" autoFocus
          rules={{ required: 'Enter a new password', minLength: { value: 8, message: 'At least 8 characters' } }}
          serverErrors={server} />
        <Field control={control} name="confirm" label="New password again" type="password" autoComplete="new-password"
          rules={{ required: 'Enter it again', validate: (v) => v === getValues('password') || "The passwords don't match" }}
          serverErrors={{}} />
        <Button type="submit" variant="contained" size="large" disabled={isLoading}>{isLoading ? 'Saving…' : 'Save new password'}</Button>
      </Box>
    </AuthShell>
  );
}
