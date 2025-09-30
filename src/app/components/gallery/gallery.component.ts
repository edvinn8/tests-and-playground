import {
  Component,
  ElementRef,
  inject,
  OnInit,
  QueryList,
  signal,
  ViewChildren,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatGridListModule } from '@angular/material/grid-list';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressSpinner } from '@angular/material/progress-spinner';

import { catchError, forkJoin, of, take } from 'rxjs';
import { Photo } from 'src/app/interfaces/photo';
import { PhotosService } from 'src/app/services/photos.service';
import { PhotoCardComponent } from '../photo-card/photo-card.component';

@Component({
  selector: 'app-gallery',
  imports: [
    MatCardModule,
    MatMenuModule,
    MatButtonModule,
    MatGridListModule,
    MatProgressSpinner,
    PhotoCardComponent,
  ],
  templateUrl: './gallery.component.html',
  styleUrl: './gallery.component.scss',
})
export class GalleryComponent implements OnInit {
  @ViewChildren(PhotoCardComponent, { read: ElementRef })
  photoCards: QueryList<ElementRef> | undefined;

  private photosService = inject(PhotosService);

  photos = signal<Photo[]>([]);

  ngOnInit() {
    this.loadBatchPhotos(5);
  }

  photoLoaded(id: string) {
    if (this.photos().at(-1)?.id === id) {
      this.loadBatchPhotos(5);
    }
  }

  loadBatchPhotos(count: number) {
    const requests = [];
    for (let i = 0; i < count; i++) {
      requests.push(this.photosService.getPhotos());
    }

    forkJoin(requests).subscribe((fetchedPhotos: Blob[]) => {
      fetchedPhotos.forEach((fetchedPhoto) => {
        const reader = new FileReader();
        reader.readAsDataURL(fetchedPhoto);
        reader.onloadend = () => {
          const url = reader.result as string;

          this.photos.update((currentPhotos) => {
            let updatedList = [...currentPhotos];
            updatedList.push({
              url,
              id: crypto.randomUUID(),
            });

            return updatedList;
          });
        };
      });
    });
  }

  loadPhotos() {
    this.photosService
      .getPhotos()
      .pipe(
        take(1),
        catchError((error) => {
          console.error('Error fetching photos', error);
          return of(null);
        })
      )
      .subscribe((fetchedPhoto: Blob | null) => {
        if (!fetchedPhoto) {
          return;
        }

        // process blob
        const reader = new FileReader();
        reader.readAsDataURL(fetchedPhoto);
        reader.onloadend = () => {
          const url = reader.result as string;

          this.photos.update((currentPhotos) => {
            let updatedList = [...currentPhotos];
            updatedList.push({
              url,
              id: crypto.randomUUID(),
            });

            return updatedList;
          });
        };
      });
  }
}
