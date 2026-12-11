import { Pipe, PipeTransform } from '@angular/core';
import { CreateIndexRequest } from '../../core/models/querylandia.models';

@Pipe({
  name: 'indexSignature',
  pure: true,
})
export class IndexSignaturePipe implements PipeTransform {
  transform(req: CreateIndexRequest | null | undefined): string {
    if (!req) return '';
    const base = `${req.table}(${req.keyColumns.join(', ')})`;
    const inc = req.includeColumns?.length ? ` INCLUDE(${req.includeColumns.join(',')})` : '';
    const part =
      req.partialColumn && req.partialValue ? ` WHERE ${req.partialColumn}='${req.partialValue}'` : '';
    return `${base}${inc}${part}`;
  }
}
