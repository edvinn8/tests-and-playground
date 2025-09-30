import { AsyncPipe, NgClass, NgTemplateOutlet } from '@angular/common';
import { Component, inject, OnInit } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { ActivatedRoute, RouterModule } from '@angular/router';
import { Observable, of, switchMap } from 'rxjs';
import { Photo } from 'src/app/interfaces/photo';
import { FavoritesService } from 'src/app/services/favorites.service';

@Component({
  selector: 'app-preview',
  imports: [
    AsyncPipe,
    MatButtonModule,
    RouterModule,
    NgTemplateOutlet,
    NgClass,
  ],
  templateUrl: './preview.component.html',
  styleUrl: './preview.component.scss',
})
export class PreviewComponent implements OnInit {
  private route: ActivatedRoute = inject(ActivatedRoute);
  private favoriteService = inject(FavoritesService);

  photo$: Observable<Photo | undefined> = of(undefined);
  showRemoveButton = true;

  ngOnInit() {
    this.photo$ = this.route.params.pipe(
      switchMap((params) => {
        const photoId = params['id'];
        const valid = this.favoriteService.isFavorite(photoId);
        this.showRemoveButton = valid;

        return of(
          valid ? this.favoriteService.getPhotoById(photoId) : undefined
        );
      })
    );
  }

  removeFromFavorites(id: string) {
    this.favoriteService.removeFromFavorites(id);
    this.showRemoveButton = false;
  }
}
