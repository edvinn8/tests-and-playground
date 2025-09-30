import { Injectable } from '@angular/core';
import { catchError, delay, Observable } from 'rxjs';
import { getRandomDelay } from '../helpers/utils';

import { galleryLoadConfig } from '@assets/config/gallery-config';

import { HttpClient } from '@angular/common/http';
import { MatSnackBar } from '@angular/material/snack-bar';

@Injectable({
  providedIn: 'root',
})
export class PhotosService {
  constructor(private http: HttpClient, private _snackBar: MatSnackBar) {}

  getPhotos(noDelay = false): Observable<Blob> {
    const url = `https://picsum.photos/seed/${crypto.randomUUID()}/400/300`;

    return this.http
      .get(url, {
        responseType: 'blob',
      })
      .pipe(
        catchError((error) => {
          console.error('Error fetching photos', error);
          this._snackBar.open('Error fetching photos', 'Close', {
            duration: 2500,
            horizontalPosition: 'end',
          });
          throw error;
        })
      );
  }
}
