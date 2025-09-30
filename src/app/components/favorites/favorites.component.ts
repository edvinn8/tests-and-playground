import { Component, inject, OnInit, signal } from '@angular/core';
import { Photo } from 'src/app/interfaces/photo';
import { FavoritesService } from 'src/app/services/favorites.service';
import { PhotoCardComponent } from '../photo-card/photo-card.component';

@Component({
  selector: 'app-favorites',
  imports: [PhotoCardComponent],
  templateUrl: './favorites.component.html',
  styleUrl: '../gallery/gallery.component.scss',
})
export class FavoritesComponent implements OnInit {
  private favoritesService = inject(FavoritesService);
  photos = signal<Photo[]>([]);

  ngOnInit() {
    const favorites = this.favoritesService.getFavorites();
    this.photos.set(favorites);
  }
}
