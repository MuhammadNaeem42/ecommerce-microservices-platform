import { Link as RouterLink } from 'react-router';
import Button from '@mui/material/Button';
import Container from '@mui/material/Container';
import EmptyState from '../components/EmptyState';

export default function NotFoundPage() {
  return (
    <Container maxWidth="md">
      <EmptyState title="This page does not exist" action={<Button variant="contained" component={RouterLink} to="/">Go to the home page</Button>}>
        The link may be old or mistyped.
      </EmptyState>
    </Container>
  );
}
