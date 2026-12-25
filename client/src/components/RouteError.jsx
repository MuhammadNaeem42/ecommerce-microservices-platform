import { isRouteErrorResponse, Link as RouterLink, useRouteError } from 'react-router';
import Button from '@mui/material/Button';
import Container from '@mui/material/Container';
import EmptyState from './EmptyState';
import NotFoundPage from '../pages/NotFoundPage';

/** Shown when a page crashes or fails to load (for example after a new release replaced its code). */
export default function RouteError() {
  const error = useRouteError();
  if (isRouteErrorResponse(error) && error.status === 404) return <NotFoundPage />;
  console.error(error);
  return (
    <Container maxWidth="md">
      <EmptyState title="This page failed to load"
        action={<>
          <Button variant="contained" onClick={() => window.location.reload()}>Reload</Button>
          <Button component={RouterLink} to="/" sx={{ ml: 1 }}>Home page</Button>
        </>}>
        Reloading usually fixes it. If it keeps happening, the store may be updating.
      </EmptyState>
    </Container>
  );
}
