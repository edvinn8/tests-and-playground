import {
  AfterViewInit,
  Component,
  computed,
  inject,
  input,
  output,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { Router, RouterModule } from '@angular/router';
import { Photo } from 'src/app/interfaces/photo';

import { FavoritesService } from 'src/app/services/favorites.service';

@Component({
  selector: 'app-photo-card',
  imports: [MatIconModule, RouterModule],
  templateUrl: './photo-card.component.html',
  styleUrl: './photo-card.component.scss',
})
export class PhotoCardComponent implements AfterViewInit {
  private router: Router = inject(Router);

  photo = input.required<Photo>();
  favoriteView = input.required<boolean>();
  photoLoaded = output<string>();
  error = false;

  id = computed(() => this.photo().id);
  url = computed(() => this.photo().url);

  private favoritesService = inject(FavoritesService);

  ngAfterViewInit() {
    this.photoLoaded.emit(this.id());
  }

  photoClicked(photo: Photo) {
    if (this.favoriteView()) {
      this.router.navigate(['/photos', photo.id]);
    } else {
      this.favoritesService.toggleFavorite(photo);
    }
  }

  isFavorite(photoId: string) {
    return this.favoritesService.isFavorite(photoId);
  }
}
