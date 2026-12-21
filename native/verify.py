"""Independently parse the synthetic export files produced by LedgerTest."""
import json
from pathlib import Path
from openpyxl import load_workbook

root = Path(__file__).parent / 'build/evidence'
for name, total in [('2024-02', .30), ('2026-12', 12350)]:
    book = load_workbook(root / (name + '.xlsx'))
    assert book.sheetnames == ['Expenses', 'Monthly totals']
    details, totals = book.worksheets
    assert list(details.values)[0] == ('Date', 'Category', 'Type', 'Amount', 'Paid by', 'Note')
    assert totals['B10'].value == totals['E10'].value == total
    assert sum(round(row[3].value*100) for row in list(details.rows)[1:]) == round(total*100)
    assert all(c.data_type == 'n' and c.number_format == '#,##0.00' for c in details['D'][1:])
    if name == '2024-02':
        assert details['F2'].value == 'চা + কফি'
        assert details['F3'].value == '=2+2' and details['F3'].data_type == 's'
    else:
        assert [totals[f'E{i}'].value for i in range(2,5)] == [6850,4500,1000]
        assert details['D2'].value == 250 and details['D3'].value == 120
    print(name, 'verified')
assert len(json.loads((root / 'all.json').read_bytes())['entries']) == 14
