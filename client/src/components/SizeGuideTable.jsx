import Table from '@mui/material/Table';
import TableBody from '@mui/material/TableBody';
import TableCell from '@mui/material/TableCell';
import TableContainer from '@mui/material/TableContainer';
import TableHead from '@mui/material/TableHead';
import TableRow from '@mui/material/TableRow';

/** A size chart: the first column (the size) is a row heading. */
export default function SizeGuideTable({ guide, caption }) {
  return (
    <TableContainer>
      <Table size="small" aria-label={caption}>
        <TableHead>
          <TableRow>
            {guide.columns.map((c, i) => <TableCell key={i} sx={{ fontWeight: 700, whiteSpace: 'nowrap' }}>{c}</TableCell>)}
          </TableRow>
        </TableHead>
        <TableBody>
          {guide.rows.map((row, r) => (
            <TableRow key={r}>
              {row.map((cell, i) => (i === 0
                ? <TableCell key={i} component="th" scope="row" sx={{ fontWeight: 700 }}>{cell}</TableCell>
                : <TableCell key={i}>{cell}</TableCell>))}
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </TableContainer>
  );
}
