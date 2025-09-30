import { Injectable, signal } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { take } from 'rxjs';
import { Photo } from '../interfaces/photo';

@Injectable({
  providedIn: 'root',
})
export class FavoritesService {
  private localStorageKey = 'favorites';
  protected readonly favorites = signal<Photo[]>([]);

  constructor(private _snackBar: MatSnackBar) {
    const storedFavorites = localStorage.getItem(this.localStorageKey);

    if (storedFavorites) {
      this.favorites.set(JSON.parse(storedFavorites));
    }
  }

  getFavorites(): Photo[] {
    return this.favorites();
  }

  toggleFavorite(photo: Photo) {
    let added = false;

    if (this.favorites().find((f) => f.id === photo.id)) {
      // remove from favorites
      this.favorites.update((old) => old.filter((p) => p.id !== photo.id));
    } else {
      added = true;
      this.favorites.update((old) => [...old, photo]);
    }

    const snackBarRef = this._snackBar.open(
      `Photo ${added ? 'added to' : 'removed from'} favorites!`,
      'Undo',
      {
        duration: 2500,
        horizontalPosition: 'end',
      }
    );

    localStorage.setItem(
      this.localStorageKey,
      JSON.stringify(this.favorites())
    );

    //Undo action - toggle again
    snackBarRef
      .onAction()
      .pipe(take(1))
      .subscribe(() => {
        this.toggleFavorite(photo);
      });
  }

  isFavorite(photoId: string) {
    return !!this.favorites().find((p) => p.id === photoId);
  }

  removeFromFavorites(photoId: string) {
    this.favorites.update((old) => old.filter((p) => p.id !== photoId));
    localStorage.setItem(
      this.localStorageKey,
      JSON.stringify(this.favorites())
    );

    this._snackBar.open(`Photo removed from favorites!`, 'OK', {
      duration: 2500,
      horizontalPosition: 'center',
    });
  }

  getPhotoById(id: string): Photo | undefined {
    const res = this.favorites().find((p) => p.id === id);
    return res;
  }
}
