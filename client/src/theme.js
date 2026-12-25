import { createTheme } from '@mui/material/styles';

// Denim ink and contrast-stitch gold: the two colours of a pair of jeans.
export const palette = {
  ink: '#1B2A41',
  slate: '#3D5A80',
  paper: '#F4F6F8',
  line: '#D9E0E8',
  stitch: '#E3A82B',
  muted: '#5B6B7F',
  // Chart series colour: slate is too grey for a data mark (fails the chroma floor), denim passes.
  chart: '#2F5FA7',
};

const headingFont = '"Bricolage Grotesque Variable", "Segoe UI", system-ui, sans-serif';
const bodyFont = '"Manrope Variable", "Segoe UI", system-ui, sans-serif';

const theme = createTheme({
  palette: {
    mode: 'light',
    primary: { main: palette.ink, contrastText: '#FFFFFF' },
    secondary: { main: palette.stitch, contrastText: palette.ink },
    background: { default: palette.paper, paper: '#FFFFFF' },
    text: { primary: palette.ink, secondary: palette.muted },
    divider: palette.line,
    success: { main: '#2E7D5B' },
    error: { main: '#B3261E' },
    warning: { main: '#A15C07' },
    info: { main: palette.slate },
  },
  shape: { borderRadius: 6 },
  typography: {
    fontFamily: bodyFont,
    fontSize: 15,
    h1: { fontFamily: headingFont, fontWeight: 700, fontSize: '2.75rem', lineHeight: 1.08, letterSpacing: '-0.02em' },
    h2: { fontFamily: headingFont, fontWeight: 700, fontSize: '2rem', lineHeight: 1.15, letterSpacing: '-0.015em' },
    h3: { fontFamily: headingFont, fontWeight: 650, fontSize: '1.5rem', lineHeight: 1.2 },
    h4: { fontFamily: headingFont, fontWeight: 650, fontSize: '1.25rem', lineHeight: 1.25 },
    h5: { fontFamily: headingFont, fontWeight: 650, fontSize: '1.0625rem' },
    h6: { fontFamily: headingFont, fontWeight: 650, fontSize: '1rem' },
    subtitle1: { fontWeight: 600 },
    body1: { lineHeight: 1.6 },
    body2: { lineHeight: 1.55 },
    button: { textTransform: 'none', fontWeight: 650, letterSpacing: 0 },
    overline: { textTransform: 'none', letterSpacing: 0, fontWeight: 600, fontSize: '0.8125rem' },
  },
  components: {
    MuiCssBaseline: {
      styleOverrides: {
        body: { WebkitFontSmoothing: 'antialiased' },
        '::selection': { background: palette.stitch, color: palette.ink },
        '@media (prefers-reduced-motion: reduce)': {
          '*, *::before, *::after': { animationDuration: '0.01ms !important', transitionDuration: '0.01ms !important' },
        },
      },
    },
    MuiButton: {
      defaultProps: { disableElevation: true },
      styleOverrides: { root: { borderRadius: 6, paddingInline: 18 }, sizeLarge: { paddingBlock: 11 } },
    },
    MuiPaper: {
      defaultProps: { elevation: 0 },
      styleOverrides: { outlined: { borderColor: palette.line } },
    },
    MuiCard: {
      defaultProps: { variant: 'outlined' },
      styleOverrides: { root: { borderRadius: 4 } },
    },
    MuiAppBar: {
      defaultProps: { elevation: 0, color: 'inherit' },
      styleOverrides: { root: { borderBottom: `1px solid ${palette.line}` } },
    },
    MuiTextField: { defaultProps: { size: 'small', fullWidth: true } },
    MuiSelect: { defaultProps: { size: 'small' } },
    MuiChip: { styleOverrides: { root: { fontWeight: 600 } } },
    MuiTableCell: {
      styleOverrides: {
        head: { fontWeight: 700, color: palette.muted, whiteSpace: 'nowrap' },
        root: { borderColor: palette.line },
      },
    },
    MuiLink: { defaultProps: { underline: 'hover' } },
  },
});

export default theme;
